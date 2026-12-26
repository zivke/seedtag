#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
"""Check that the app's plain text has no expert terms (reports/2026-12-05-start-page-proposal.md, section 6).

The app's text comes in three layers: what to do or what happened, why (behind Learn more), and the technical layer,
shown only with Show technical details on. This checks the first two: every Kotlin string literal in the app's main
source set, except

- the first argument of TechNote(...) and a `detail = ...` argument (the technical layer),
- a Fact(...) call with `technical = true`,
- a literal on a line, or in a declaration, marked `// technical` (text only experts see: the About page's licences,
  a technical switch's own line), and
- text that isn't shown: an exception's message that never reaches the screen, a regex.

A term is fine in the plain layer if the literal also says it in plain words, which this can't judge: put such a
literal in the technical layer, or reword it.

    python3 tools/check-plain.py    # exits 1 on any problem (part of make check)
"""

import glob
import importlib.util
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")

_spec = importlib.util.spec_from_file_location("check_marks", os.path.join(ROOT, "tools", "check-marks.py"))
marks = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(marks)

# Terms a beginner shouldn't meet: acronyms as written, words in any case.
BANNED = [
    re.compile(r"\bNDEF\b"),
    re.compile(r"\bNTAG(?:21x)?\b"),
    re.compile(r"\bTLVs?\b"),
    re.compile(r"\bBIP39\b"),
    re.compile(r"\bBase64\b"),
    re.compile(r"\bArgon2(id)?\b"),
    re.compile(r"\bAES\b"),
    re.compile(r"\bUID\b"),
    re.compile(r"\bAPK\b"),
    re.compile(r"seedtag\.py"),
    re.compile(r"\bentropy\b", re.I),
    re.compile(r"\bchecksum\b", re.I),
    re.compile(r"\blookalikes?\b", re.I),
    re.compile(r"\bPWD\b|\bPACK\b|\bAUTH0\b|\bCFGLCK\b"),
]

# Calls whose arguments aren't text the user reads.
UNSHOWN_CALLS = (
    "IOException(",
    "IllegalStateException(",
    "IllegalArgumentException(",
    "Regex(",
    "require(",
    "check(",
    "error(",
    "Log.",
)


def spans_of_calls(src, name):
    """(start, end) of the argument list of every call to [name] (e.g. "TechNote(")."""
    out = []
    for m in re.finditer(r"(?<![\w.])" + re.escape(name), src):
        start, depth, j = m.end(), 1, m.end()
        while j < len(src) and depth:
            c = src[j]
            if c == '"':
                j = marks.end_of_literal(src, j)
            elif c in "([{":
                depth += 1
            elif c in ")]}":
                depth -= 1
            j += 1
        out.append((start, j))
    return out


def detail_spans(src):
    """(start, end) of each `detail = …` argument."""
    out = []
    for m in re.finditer(r"\bdetail\s*=\s*", src):
        out.append((m.end(), m.end() + len(marks.first_argument(src, m.end()))))
    return out


def technical_facts(src):
    """(start, end) of each Fact(...) call with technical = true."""
    return [(a, b) for a, b in spans_of_calls(src, "Fact(") if re.search(r"technical\s*=\s*true", src[a:b])]


def marked_technical(src, at):
    """The literal at [at] is in a declaration or on a line marked `// technical`."""
    line_end = src.find("\n", at)
    line = src[src.rfind("\n", 0, at) + 1 : line_end if line_end >= 0 else None]
    if "// technical" in line:
        return True
    # A declaration whose first line carries the mark: the literal is inside it if no blank line or new
    # declaration comes in between.
    head = src.rfind("// technical", 0, at)
    if head < 0:
        return False
    between = src[head:at]
    return "\n\n" not in between and not re.search(r"\n\s*(internal |private )?(const )?(val|fun|class) ", between[1:])


def selftest():
    src = (
        'TechNote("NDEF here")\nText("NDEF there")\nFact("Chip", "NTAG213", technical = true)\n'
        'Failed("plain", detail = "NDEF data")\nval x = "AES" // technical\n'
    )
    found = [t for at, t in marks.literals(src) if problem(src, at, t)]
    assert found == ["NDEF there"], found


def problem(src, at, text):
    if not any(b.search(text) for b in BANNED):
        return False
    for spans in (spans_of_calls(src, "TechNote("), detail_spans(src), technical_facts(src)):
        if any(a <= at < b for a, b in spans):
            return False
    for call in UNSHOWN_CALLS:
        if any(a <= at < b for a, b in spans_of_calls(src, call)):
            return False
    return not marked_technical(src, at)


def main():
    selftest()
    # Core too (board C21): its exception messages are shown as they are.
    files = sorted(
        glob.glob(os.path.join(ROOT, "app/src/main/java/**/*.kt"), recursive=True)
        + glob.glob(os.path.join(ROOT, "core/src/main/kotlin/**/*.kt"), recursive=True)
    )
    problems = []
    for f in files:
        with open(f, encoding="utf-8") as fh:
            src = fh.read()
        for at, text in marks.literals(src):
            if problem(src, at, text):
                terms = sorted({m.group(0) for b in BANNED for m in b.finditer(text)})
                where = f"{os.path.relpath(f, ROOT)}:{src.count(chr(10), 0, at) + 1}"
                problems.append(f"{where}: {', '.join(terms)} in plain text: {text[:90]!r}")
    for p in problems:
        print("!! " + p, file=sys.stderr)
    if problems:
        print(f"!! {len(problems)} literals with expert terms in the plain layer", file=sys.stderr)
        sys.exit(1)
    print(">> Plain text: no expert terms outside the technical layer")


if __name__ == "__main__":
    main()
