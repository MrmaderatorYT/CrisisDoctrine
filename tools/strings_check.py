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
RES = os.path.join(PROJECT_DIR, "app", "src", "main", "res", "values")
SRC_ROOT = os.path.join(PROJECT_DIR, "app", "src", "main", "java")

STRING_RE = re.compile(r'<string name="([^"]+)"[^>]*>(.*?)</string>', re.S)
PLACEHOLDER_RE = re.compile(r"%(\d+)\$([a-zA-Z])")
CALL_RE = re.compile(r"(TextRef\.res|getString|getQuantityString)\(\s*R\.string\.(\w+)\s*(,|\))")

# Expressions that are certainly text. Anything else is assumed numeric-or-fine; the point is to
# catch the mistake, not to type-check Java.
TEXTUAL_HINTS = ("String.valueOf", "getNameKey", "getDescriptionKey", "getRegionNameKey")


def read_templates():
    templates = {}
    for filename in sorted(os.listdir(RES)):
        if not filename.endswith(".xml"):
            continue
        body = io.open(os.path.join(RES, filename), encoding="utf-8").read()
        for name, value in STRING_RE.findall(body):
            if name in templates:
                raise ValueError("Duplicate string resource: " + name)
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


# Prefixes of keys the MODEL hands to the UI as name keys. These are resolved by name at runtime,
# so a missing string is invisible until someone looks at the screen — which is exactly how the
# doctrine tree shipped rendering "doctrine_branch_security" as its own heading.
KEY_PREFIXES = (
    "region_", "perk_", "archetype_", "difficulty_", "speaker_", "quote_",
    "doctrine_", "terrain_", "power_", "diplo_driver_", "faction_prefix_", "republic_",
)

KEY_LITERAL_RE = re.compile(r'"([a-z][a-z0-9_]{3,})"')

# Literals that look like name keys but are not: SharedPreferences keys share the naming style and
# can collide with a resource prefix ("region_map_mode" reads exactly like a region key). Matched on
# the constant they are assigned to rather than on the value, since the value is the ambiguous part.
NON_KEY_ASSIGNMENT_RE = re.compile(r'\b(?:PREF|PREFS|KEY|FILE)_[A-Z0-9_]*\s*=\s*"([a-z][a-z0-9_]*)"')
DOCTRINE_ADD_RE = re.compile(r'add\(\s*"([a-z0-9_]+)"\s*,\s*DoctrineBranch\.')


def collect_model_keys():
    """
    Name keys the model can produce, gathered from the sources rather than from a list here.

    Two sources: string literals that look like name keys, and doctrine ids, whose keys are
    DERIVED (doctrine_<id> / doctrine_<id>_desc) and therefore never appear as literals anywhere.
    That derivation is precisely why the doctrine strings went unnoticed.
    """
    keys = set()
    for folder, _, files in os.walk(SRC_ROOT):
        for name in sorted(files):
            if not name.endswith(".java"):
                continue
            text = io.open(os.path.join(folder, name), encoding="utf-8").read()
            excluded = set(NON_KEY_ASSIGNMENT_RE.findall(text))
            for literal in KEY_LITERAL_RE.findall(text):
                if literal in excluded:
                    continue
                # A literal ending in '_' is a prefix being concatenated (getNameKey builds
                # "doctrine_" + id), not a key in its own right.
                if literal.startswith(KEY_PREFIXES) and not literal.endswith("_"):
                    keys.add(literal)
            for doctrine_id in DOCTRINE_ADD_RE.findall(text):
                keys.add("doctrine_" + doctrine_id)
                keys.add("doctrine_" + doctrine_id + "_desc")
    return keys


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

    model_keys = collect_model_keys()
    for key in sorted(model_keys):
        if key not in templates:
            problems.append(
                "R.string.%s is used as a name key by the model but has no string — it would "
                "render as the raw key" % key)

    print("checked %d call site(s) and %d model name key(s) against %d template(s)"
          % (checked, len(model_keys), len(templates)))
    if problems:
        print("\n%d problem(s):" % len(problems))
        for problem in problems:
            print("  %s" % problem)
        return 1
    print("every call site matches its template in count and conversion type")
    return 0


if __name__ == "__main__":
    sys.exit(main())
