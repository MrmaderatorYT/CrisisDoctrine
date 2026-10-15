#!/usr/bin/env python3
"""
Localization guard for all XML string resources against every translated values folder.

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
ARRAY_RE = re.compile(r'<string-array name="([^"]+)">(.*?)</string-array>', re.S)
PLACEHOLDER_RE = re.compile(r"%(\d+)\$([a-zA-Z])")


def read_strings(path):
    with io.open(path, encoding="utf-8") as handle:
        body = handle.read()
    return dict(STRING_RE.findall(body))


def read_folder_strings(folder):
    result = {}
    for filename in sorted(os.listdir(os.path.join(RES_DIR, folder))):
        if not filename.endswith(".xml"):
            continue
        for key, value in read_strings(os.path.join(RES_DIR, folder, filename)).items():
            if key in result:
                raise ValueError("Duplicate string resource in %s: %s" % (folder, key))
            result[key] = value
    return result


def read_arrays(folder):
    """
    Narrative pools, as {name: item count}.

    Counts are deliberately NOT compared across locales: the renderer resolves a variant as
    seed mod length, precisely so each language can carry as many phrasings as it wants. What
    must match is which families exist — a missing family silently falls back to nar_unknown,
    so that locale would quietly lose an entire event's prose.
    """
    result = {}
    path = os.path.join(RES_DIR, folder, "narrative.xml")
    if not os.path.exists(path):
        return result
    body = io.open(path, encoding="utf-8").read()
    for name, items in ARRAY_RE.findall(body):
        result[name] = items.count("<item>")
    return result


def placeholders(value):
    """-> {index: conversion}, e.g. {'1': 's', '2': 'd'}."""
    return {index: conversion for index, conversion in PLACEHOLDER_RE.findall(value)}


def main():
    base_path = os.path.join(RES_DIR, "values", "strings.xml")
    if not os.path.exists(base_path):
        sys.exit("base strings.xml not found at %s" % base_path)
    base = read_folder_strings("values")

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

    # Android requires an apostrophe inside a resource body to be escaped. aapt's error for this
    # names neither the file nor the string, so it is expensive to find by hand — and easy to
    # reintroduce every time prose is added.
    for folder in ["values"] + [n for n in os.listdir(RES_DIR) if n.startswith("values-")]:
        for filename in sorted(os.listdir(os.path.join(RES_DIR, folder))):
            if not filename.endswith(".xml"):
                continue
            path = os.path.join(RES_DIR, folder, filename)
            if not os.path.exists(path):
                continue
            body = io.open(path, encoding="utf-8").read()
            for pattern in (r"<string name=\"([^\"]+)\"[^>]*>(.*?)</string>",
                            r"<item>(.*?)</item>"):
                for match in re.finditer(pattern, body, re.S):
                    text = match.group(match.lastindex)
                    label = match.group(1) if match.lastindex > 1 else text[:40]
                    for i, ch in enumerate(text):
                        if ch == "'" and (i == 0 or text[i - 1] != "\\"):
                            problems.append(
                                "%s/%s: unescaped apostrophe in %s"
                                % (folder, filename, label))
                            break

    base_arrays = read_arrays("values")
    for name, count in sorted(base_arrays.items()):
        if count == 0:
            problems.append("values/narrative.xml: %s is empty" % name)

    locales = sorted(
        name for name in os.listdir(RES_DIR)
        if name.startswith("values-")
        and os.path.exists(os.path.join(RES_DIR, name, "strings.xml")))

    if not locales:
        print("no translated locales found; checked %d base strings" % len(base))

    for locale in locales:
        path = os.path.join(RES_DIR, locale, "strings.xml")
        translated = read_folder_strings(locale)
        label = "%s" % locale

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

        arrays = read_arrays(locale)
        for name in sorted(set(base_arrays) - set(arrays)):
            problems.append("%s/narrative.xml: missing pool %s — that locale would fall back to "
                            "nar_unknown for the whole family" % (locale, name))
        for name in sorted(set(arrays) - set(base_arrays)):
            problems.append("%s/narrative.xml: pool %s does not exist in the base locale"
                            % (locale, name))
        for name in sorted(set(arrays) & set(base_arrays)):
            if arrays[name] == 0:
                problems.append("%s/narrative.xml: %s is empty" % (locale, name))

        print("%-22s %3d keys, %2d narrative pool(s)"
              % (locale, len(translated), len(arrays)))

    print("%-22s %3d keys, %2d narrative pool(s)"
          % ("values (base)", len(base), len(base_arrays)))

    if problems:
        print("\n%d problem(s):" % len(problems))
        for problem in problems:
            print("  %s" % problem)
        return 1
    print("\nall locales agree on keys and placeholders")
    return 0


if __name__ == "__main__":
    sys.exit(main())
