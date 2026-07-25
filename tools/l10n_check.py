#!/usr/bin/env python3
"""
Localization guard for values/strings.xml against every values-<locale>/strings.xml.

Checks, in order of how quietly each one breaks in production:

  1. Key parity. A key missing from a translation falls back to English silently.
  2. Placeholder parity. `%1$s` vs `%1$d` is the dangerous one: passing a String where the
     translation says `%d` throws IllegalFormatConversionException at render time, in that
     locale only, which is exactly the bug nobody catches before shipping.
  3. Journal templates use only `%N$s`. LogEntry args are always Strings, so a `%N$d` in any
     `log_*` template is guaranteed to crash the journal when that entry appears.

Exits non-zero on any problem, so it can gate a commit.

    python3 tools/l10n_check.py
"""

import io
import os
import re
import sys

PROJECT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES_DIR = os.path.join(PROJECT_DIR, "app", "src", "main", "res")

STRING_RE = re.compile(r'<string name="([^"]+)"[^>]*>(.*?)</string>', re.S)
PLACEHOLDER_RE = re.compile(r"%(\d+)\$([a-zA-Z])")


def read_strings(path):
    with io.open(path, encoding="utf-8") as handle:
        body = handle.read()
    return dict(STRING_RE.findall(body))


def placeholders(value):
    """-> {index: conversion}, e.g. {'1': 's', '2': 'd'}."""
    return {index: conversion for index, conversion in PLACEHOLDER_RE.findall(value)}


def main():
    base_path = os.path.join(RES_DIR, "values", "strings.xml")
    if not os.path.exists(base_path):
        sys.exit("base strings.xml not found at %s" % base_path)
    base = read_strings(base_path)

    problems = []

    # Rule 3 applies to the base locale too.
    for key, value in sorted(base.items()):
        if not key.startswith("log_"):
            continue
        for index, conversion in sorted(placeholders(value).items()):
            if conversion != "s":
                problems.append(
                    "values/strings.xml: %s uses %%%s$%s — journal templates must use only "
                    "$s, because LogEntry arguments are always Strings"
                    % (key, index, conversion))

    locales = sorted(
        name for name in os.listdir(RES_DIR)
        if name.startswith("values-")
        and os.path.exists(os.path.join(RES_DIR, name, "strings.xml")))

    if not locales:
        print("no translated locales found; checked %d base strings" % len(base))

    for locale in locales:
        path = os.path.join(RES_DIR, locale, "strings.xml")
        translated = read_strings(path)
        label = "%s/strings.xml" % locale

        for key in sorted(set(base) - set(translated)):
            problems.append("%s: missing key %s" % (label, key))
        for key in sorted(set(translated) - set(base)):
            problems.append("%s: key %s does not exist in the base locale" % (label, key))

        for key in sorted(set(base) & set(translated)):
            expected = placeholders(base[key])
            actual = placeholders(translated[key])
            if expected == actual:
                continue
            for index in sorted(set(expected) | set(actual)):
                want = expected.get(index)
                got = actual.get(index)
                if want == got:
                    continue
                if want is None:
                    problems.append(
                        "%s: %s has an extra placeholder %%%s$%s" % (label, key, index, got))
                elif got is None:
                    problems.append(
                        "%s: %s is missing placeholder %%%s$%s" % (label, key, index, want))
                else:
                    problems.append(
                        "%s: %s placeholder %%%s$ is $%s but the base locale has $%s"
                        % (label, key, index, got, want))

        print("%-22s %3d keys" % (locale, len(translated)))

    print("%-22s %3d keys" % ("values (base)", len(base)))

    if problems:
        print("\n%d problem(s):" % len(problems))
        for problem in problems:
            print("  %s" % problem)
        return 1
    print("\nall locales agree on keys and placeholders")
    return 0


if __name__ == "__main__":
    sys.exit(main())
