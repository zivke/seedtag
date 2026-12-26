#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
"""Cross-check gradle/verification-metadata.xml against the repositories.

`make deps-metadata` records the SHA-256 of every dependency file in Gradle's local cache, so
it trusts whatever was downloaded first. This checks each of those files against what its
repository publishes (the .sha1 next to it, or the file itself when there's no .sha1), so a
poisoned cache or a bad download is caught before the checksums are committed.

    python3 tools/check-deps.py            # needs network access; exits 1 on any mismatch
    python3 tools/check-deps.py --config   # offline: only the <configuration> block (before every build)

The <configuration> block decides what isn't checked at all, so a <trust> or a key added there could hide in a
long diff (board B36): it must be exactly what's allowed below, and every artifact must have a SHA-256.

It reads the cache in $GRADLE_USER_HOME (default ~/.gradle), like Gradle.
"""

import hashlib
import json
import os
import re
import sys
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor

NS = "{https://schema.gradle.org/dependency-verification}"
META = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "gradle", "verification-metadata.xml")
GRADLE_HOME = os.environ.get("GRADLE_USER_HOME") or os.path.expanduser("~/.gradle")
CACHE = os.path.join(GRADLE_HOME, "caches", "modules-2", "files-2.1")
REPOS = [  # the repositories in settings.gradle.kts
    "https://dl.google.com/dl/android/maven2/",
    "https://repo.maven.apache.org/maven2/",
    "https://plugins.gradle.org/m2/",
]


def fetch(url):
    for attempt in range(3):
        try:
            return urllib.request.urlopen(url, timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
        except OSError:
            pass
    raise OSError(f"can't fetch {url}")


def remote_name(folder, name):
    """Gradle module metadata can give a file a logical name that differs from its URL."""
    for h in os.listdir(folder):
        for m in os.listdir(os.path.join(folder, h)):
            if m.endswith(".module"):
                with open(os.path.join(folder, h, m)) as fh:
                    for variant in json.load(fh).get("variants", []):
                        for f in variant.get("files", []):
                            if f.get("name") == name:
                                return f.get("url", name)
    return name


def check(job):
    group, module, version, name, want = job
    folder = os.path.join(CACHE, group, module, version)
    path = (
        f"{group.replace('.', '/')}/{module}/{version}/{remote_name(folder, name) if os.path.isdir(folder) else name}"
    )
    for repo in REPOS:
        sha1 = fetch(repo + path + ".sha1")
        if sha1 is not None:
            data = None
            if os.path.isdir(folder):
                for h in os.listdir(folder):
                    p = os.path.join(folder, h, name)
                    if os.path.exists(p):
                        with open(p, "rb") as fh:
                            candidate = fh.read()
                        if hashlib.sha256(candidate).hexdigest() == want:
                            data = candidate
            if data is not None:
                ok = hashlib.sha1(data).hexdigest() == sha1.decode().split()[0].strip().lower()
                return ("OK" if ok else "MISMATCH", job, repo)
        data = fetch(repo + path)
        if data is not None:
            return ("OK" if hashlib.sha256(data).hexdigest() == want else "MISMATCH", job, repo)
    return ("NOT FOUND", job, None)


# The whole <configuration> block as allowed: metadata verified, signatures not used, and only IDE-only source and
# javadoc jars trusted without a checksum. Anything else (another <trust>, trusted or ignored keys, key servers)
# fails until it's been looked at and added here.
ALLOWED_CONFIG = [
    ("verify-metadata", (), "true"),
    ("verify-signatures", (), "false"),
    (
        "trusted-artifacts",
        (
            ("trust", (("file", ".*-javadoc[.]jar"), ("regex", "true"))),
            ("trust", (("file", ".*-sources[.]jar"), ("regex", "true"))),
        ),
        "",
    ),
]


def config_problems(root):
    problems = []
    configs = root.findall(NS + "configuration")
    if len(configs) != 1:
        return [f"{len(configs)} <configuration> blocks, expected 1"]
    found = []
    for child in configs[0]:
        tag = child.tag.replace(NS, "")
        trusts = tuple((t.tag.replace(NS, ""), tuple(sorted(t.attrib.items()))) for t in child)
        found.append((tag, trusts, (child.text or "").strip() if not trusts else ""))
    if found != ALLOWED_CONFIG:
        problems.append("the <configuration> block isn't the allowed one (tools/check-deps.py, ALLOWED_CONFIG)")
    for c in root.iter(NS + "component"):
        for a in c.iter(NS + "artifact"):
            if a.find(NS + "sha256") is None:
                problems.append(f"{c.get('group')}:{c.get('name')}:{c.get('version')} {a.get('name')} has no sha256")
    return problems


GRADLE_PROPERTIES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "gradle.properties")


def properties_problems(path=GRADLE_PROPERTIES):
    """Board C28: gradle.properties can switch verification off (org.gradle.dependency.verification=off or lenient)
    without touching the guarded <configuration> block. Only strict, or nothing, passes."""
    problems = []
    try:
        with open(path, encoding="utf-8") as f:
            lines = f.read().splitlines()
    except FileNotFoundError:
        return problems
    for n, line in enumerate(lines, 1):
        if not line.strip() or line.lstrip().startswith(("#", "!")):
            continue
        # A .properties file also takes "key: value", "key value", \uXXXX and a line that goes on after a backslash
        # (board F31). None of those is needed, so only the plain form passes, and nothing can hide in the others.
        m = re.fullmatch(r"\s*([A-Za-z0-9._-]+)\s*=([^\\]*)", line)
        if not m:
            problems.append(f"line {n} isn't a plain key=value line without a backslash")
        elif m.group(1) == "org.gradle.dependency.verification":
            if m.group(2).strip() != "strict":
                problems.append(f"line {n} sets dependency verification to {m.group(2).strip()!r}")
        elif "verification" in line.lower():  # also -Dorg.gradle.dependency.verification=off in org.gradle.jvmargs
            problems.append(f"line {n} mentions verification, and may change it")
    return problems


def main():
    root = ET.parse(META).getroot()
    problems = config_problems(root)
    for p in problems:
        print(f"!! gradle/verification-metadata.xml: {p}", file=sys.stderr)
    for p in properties_problems():
        print(f"!! gradle.properties: {p}", file=sys.stderr)
        problems.append(p)
    if problems or sys.argv[1:] == ["--config"]:
        if not problems:
            print(">> gradle/verification-metadata.xml: configuration OK")
        return 1 if problems else 0
    jobs = []
    for c in root.iter(NS + "component"):
        for a in c.iter(NS + "artifact"):
            jobs.append(
                (c.get("group"), c.get("name"), c.get("version"), a.get("name"), a.find(NS + "sha256").get("value"))
            )
    with ThreadPoolExecutor(6) as ex:
        results = list(ex.map(check, jobs))
    bad = [r for r in results if r[0] != "OK"]
    for status, (g, m, v, name, _), _ in bad:
        print(f"!! {status}: {g}:{m}:{v} {name}", file=sys.stderr)
    print(f">> {len(results) - len(bad)} of {len(results)} dependency files match their repository")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
