#!/usr/bin/env python3
"""
Checks every string-formatting call site in Java against the template it uses.

Two failure modes, both of which only surface at render time and only on the screen that
happens to use the string — which is how a level-up screen shipped displaying its own raw
template, "Level %1$d — choose a specialization", instead of a level:

  1. Argument COUNT mismatch  -> MissingFormatArgumentException
  2. Argument TYPE mismatch   -> IllegalFormatConversionException
     A template declaring %1$d handed a String throws. TextRef.res takes Object precisely so
     numbers can stay numbers; passing String.valueOf(n) into a %d template defeats that.

Run alongside tools/l10n_check.py, which checks the resources against each other. This one
checks the code against the resources.

    python3 tools/strings_check.py
"""

import io
import os
import re
import sys

PROJECT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(PROJECT_DIR, "app", "src", "main", "res", "values", "strings.xml")
SRC_ROOT = os.path.join(PROJECT_DIR, "app", "src", "main", "java")

STRING_RE = re.compile(r'<string name="([^"]+)"[^>]*>(.*?)</string>', re.S)
PLACEHOLDER_RE = re.compile(r"%(\d+)\$([a-zA-Z])")
CALL_RE = re.compile(r"(TextRef\.res|getString|getQuantityString)\(\s*R\.string\.(\w+)\s*(,|\))")

# Expressions that are certainly text. Anything else is assumed numeric-or-fine; the point is to
# catch the mistake, not to type-check Java.
TEXTUAL_HINTS = ("String.valueOf", "getNameKey", "getDescriptionKey", "getRegionNameKey")


def read_templates():
    body = io.open(RES, encoding="utf-8").read()
    templates = {}
    for name, value in STRING_RE.findall(body):
        templates[name] = dict(PLACEHOLDER_RE.findall(value))
    return templates


def split_top_level_args(text, start):
    """Argument expressions of a call whose '(' has already been consumed up to `start`."""
    args, depth, current, i = [], 0, [], start
    while i < len(text):
        ch = text[i]
        if ch in "([":
            depth += 1
        elif ch in ")]":
            if depth == 0:
                break
            depth -= 1
        elif ch == "," and depth == 0:
            args.append("".join(current).strip())
            current = []
            i += 1
            continue
        current.append(ch)
        i += 1
    tail = "".join(current).strip()
    if tail:
        args.append(tail)
    return args


def main():
    templates = read_templates()
    problems = []
    checked = 0

    for folder, _, files in os.walk(SRC_ROOT):
        for name in sorted(files):
            if not name.endswith(".java"):
                continue
            text = io.open(os.path.join(folder, name), encoding="utf-8").read()
            for match in CALL_RE.finditer(text):
                kind, key, terminator = match.group(1), match.group(2), match.group(3)
                if key not in templates:
                    problems.append("%s: R.string.%s does not exist" % (name, key))
                    continue
                spec = templates[key]
                args = [] if terminator == ")" else split_top_level_args(text, match.end(2) + 1)
                checked += 1

                if len(args) != len(spec):
                    problems.append(
                        "%s: R.string.%s declares %d placeholder(s) but is passed %d argument(s)"
                        % (name, key, len(spec), len(args)))
                    continue

                for position, conversion in sorted(spec.items()):
                    index = int(position) - 1
                    if index < 0 or index >= len(args):
                        continue
                    expression = args[index]
                    textual = (any(hint in expression for hint in TEXTUAL_HINTS)
                               or expression.startswith('"'))
                    if conversion != "s" and textual:
                        problems.append(
                            "%s: R.string.%s wants %%%s$%s but argument %d is text (%s)"
                            % (name, key, position, conversion, index + 1, expression[:60]))

    print("checked %d call site(s) against %d template(s)" % (checked, len(templates)))
    if problems:
        print("\n%d problem(s):" % len(problems))
        for problem in problems:
            print("  %s" % problem)
        return 1
    print("every call site matches its template in count and conversion type")
    return 0


if __name__ == "__main__":
    sys.exit(main())
