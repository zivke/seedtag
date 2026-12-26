#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zivke
"""Check the marks in the app's text (core/.../Marks.kt): `**Scan tag**` for something to tap, `*Tag erased*`
for something to read.

- Every name marked in a Kotlin string literal is one the app shows: the exact text of another string literal
  (a button, tab, title or label), a constant's (`**$COPY_BUTTON**`), a README section (`*Recovering on a
  computer*`), or one of OTHER_APPS below. So renaming a button fails here until the text that names it follows.
- No star is left over: each literal's marks open and close in it, and the app's prose (a literal with a space)
  has no other stars.
- A Text( call whose first argument holds a marked literal goes through marked(), or the stars would show.

The parsing follows Marks.spans; keep the two in step.

    python3 tools/check-marks.py    # exits 1 on any problem (part of make check)
"""

import glob
import os
import re
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")

# Names on screens that aren't SeedTag's: Android's settings, NFC Tools' menus, and the close icon (drawn, so no
# string literal holds it).
OTHER_APPS = {
    "Settings › Accessibility",
    "Developer options",
    "USB debugging",
    "Wireless debugging",
    "Revoke USB debugging authorizations",
    "OTHER › Read memory",
    "Export .nfc",
    "✕",
}


def literals(src):
    """(offset, raw text) of each string literal in Kotlin [src], outside comments; templates kept as written."""
    out, i, n = [], 0, len(src)
    while i < n:
        if src.startswith("//", i):
            i = src.find("\n", i)
            i = n if i < 0 else i
        elif src.startswith("/*", i):
            i = src.find("*/", i) + 2
        elif src[i] == "'":
            i = src.find("'", i + 2 if src[i + 1] == "\\" else i + 1) + 1
        elif src[i] == '"':
            j = end_of_literal(src, i)
            out.append((i, src[i + 1 : j]))
            i = j + 1
        else:
            i += 1
    return out


def end_of_literal(src, i):
    """Index of the closing quote of the literal opening at [i]."""
    j = i + 1
    while src[j] != '"':
        if src[j] == "\\":
            j += 2
        elif src.startswith("${", j):
            depth, j = 1, j + 2
            while depth:
                if src[j] == "{":
                    depth += 1
                elif src[j] == "}":
                    depth -= 1
                elif src[j] == '"':
                    j = end_of_literal(src, j)
                j += 1
        else:
            j += 1
    return j


def spans(text):
    """Marks.spans: [(text, style)] with style '' (plain), 'tap' or 'read'."""
    out, plain, i, after_star = [], "", 0, False

    def closing(start, stars):
        j = start
        while j < len(text) and text[j] != "\n":
            if text.startswith("\\*", j):
                j += 2
                continue
            if text[j] == "*":
                run = 2 if text.startswith("**", j) else 1
                return j if run == stars else -1
            j += 1
        return -1

    while i < len(text):
        if text.startswith("\\*", i):
            plain, i, after_star = plain + "*", i + 2, False
            continue
        stars = 0 if after_star else 2 if text.startswith("**", i) else 1 if text[i] == "*" else 0
        close = closing(i + stars, stars) if stars else -1
        if close > i + stars:
            if plain:
                out.append((plain, ""))
                plain = ""
            out.append((text[i + stars : close], "tap" if stars == 2 else "read"))
            i, after_star = close + stars, False
        else:
            after_star = text[i] == "*"
            plain, i = plain + text[i], i + 1
    if plain:
        out.append((plain, ""))
    return out


def first_argument(src, i):
    """The source of the first argument of the call whose parenthesis opens just before [i]."""
    depth, j = 0, i
    while j < len(src):
        c = src[j]
        if c == '"':
            j = end_of_literal(src, j)
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            if depth == 0:
                break
            depth -= 1
        elif c == "," and depth == 0:
            break
        j += 1
    return src[i:j].strip()


def selftest():
    """The cases MarksTest checks, so this copy of the rules can't drift from Marks.kt unseen."""

    def strip(t):
        return "".join(s for s, _ in spans(t))

    assert spans("Tap **Scan tag**, then wait for *Tag found*.") == [
        ("Tap ", ""),
        ("Scan tag", "tap"),
        (", then wait for ", ""),
        ("Tag found", "read"),
        (".", ""),
    ]
    for s in ["", "plain", "a * b", "2 ** 3", "**open", "*open", "**", "****", "*", "a *\nb*", "**a*", "*a**"]:
        assert strip(s) == s and not [n for n, st in spans(s) if st], s
    assert strip("**a\nb**") == "**a\nb**"
    assert [x for x in spans("**a\nb *x*") if x[1]] == [("x", "read")]
    for name in ["**Hide**", "*x*", "a*b", "\\*", "*"]:
        text = name.replace("*", "\\*") + " has access: tap **Settings**"
        assert strip(text) == name + " has access: tap Settings", name
        assert [x for x in spans(text) if x[1]] == [("Settings", "tap")], name
    assert spans("\\**a*") == [("*", ""), ("a", "read")]


def main():
    selftest()
    files = sorted(
        glob.glob(os.path.join(ROOT, "app/src/*/java/**/*.kt"), recursive=True)
        + glob.glob(os.path.join(ROOT, "core/src/main/kotlin/**/*.kt"), recursive=True)
    )
    sources = {}
    for f in files:
        with open(f, encoding="utf-8") as fh:
            sources[f] = fh.read()
    texts = {f: literals(s) for f, s in sources.items()}
    labels = {t for lits in texts.values() for _, t in lits}
    consts = {
        m.group(1): m.group(2)
        for s in sources.values()
        for m in re.finditer(r'const val (\w+) = "((?:[^"\\]|\\.)*)"', s)
    }
    with open(os.path.join(ROOT, "README.md"), encoding="utf-8") as fh:
        readme = fh.read()
    sections = set(re.findall(r"^#+ (.+?)\s*$", readme, re.M))
    problems = []
    for f, lits in texts.items():
        src = sources[f]
        for at, text in lits:
            where = f"{os.path.relpath(f, ROOT)}:{src.count(chr(10), 0, at) + 1}"
            for name, style in spans(text):
                if not style:
                    # Prose has spaces; a regex or a list of characters doesn't.
                    if " " in text and "*" in name.replace("\\*", ""):
                        problems.append(f"{where}: a star that marks nothing: {text[:80]!r}")
                    continue
                const = re.fullmatch(r"\$\{?(\w+)\}?", name)
                known = (
                    name in labels
                    or (const and const.group(1) in consts)
                    or name in OTHER_APPS
                    or (style == "read" and name in sections)
                )
                if not known:
                    problems.append(
                        f"{where}: **{name}** isn't a label the app shows"
                        if style == "tap"
                        else f"{where}: *{name}* isn't a title or label the app shows, nor a README section"
                    )
        if "/app/" in f:
            for m in re.finditer(r"(?<![\w.])Text\(", src):
                arg = first_argument(src, m.end())
                if arg.startswith("marked("):
                    continue
                if any(style for _, t in literals(arg) for _, style in spans(t)):
                    line = src.count("\n", 0, m.start()) + 1
                    problems.append(
                        f"{os.path.relpath(f, ROOT)}:{line}: marked text shown without marked(): {arg[:60]!r}"
                    )
    for p in problems:
        print("!! " + p, file=sys.stderr)
    if problems:
        sys.exit(1)
    names = sum(1 for lits in texts.values() for _, t in lits for _, s in spans(t) if s)
    print(f">> Marks: {names} names in the app's text, all known")


if __name__ == "__main__":
    main()
