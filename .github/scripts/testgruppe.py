"""Teilt alle Servertests auf gleichzeitig laufende Gruppen auf: testgruppe.py NUMMER ANZAHL schreibt die Auswahl für -Dtest.

Neue Tests kommen von selbst in eine Gruppe. Lässt sich ein Test keiner zuordnen, bricht das Skript ab, damit keiner unbemerkt ausfällt.
"""
import re
import sys
from pathlib import Path

ANNOTATION = re.compile(r"^\s*@(?:Test|ParameterizedTest|RepeatedTest|TestFactory)\b", re.M)
METHOD = re.compile(r"^\s*@Test\b(?:\s*@\w+(?:\([^)]*\))?)*\s+(?:public )?void (\w+)\(", re.M)
# Dauert allein so lange wie alle anderen zusammen und wird deshalb nach Methoden geteilt.
SPLIT = {"DiscordTest"}


def tests():
    for path in sorted(Path("backend").glob("*/src/test/java/**/*.java")):
        text = path.read_text()
        count = len(ANNOTATION.findall(text))
        if not count:
            continue
        name = path.stem
        if not name.endswith("Test"):
            sys.exit(f"{path}: Testklassen müssen auf Test enden.")
        if name in SPLIT:
            methods = METHOD.findall(text)
            if len(set(methods)) != count:
                sys.exit(f"{path}: {count} Tests, aber {len(set(methods))} Methoden erkannt.")
            yield from ((21, name, method) for method in methods)
        else:
            yield count * (4 if path.parent.name == "it" else 1), name, None


def groups(size):
    result = [[0, {}] for _ in range(size)]
    for weight, name, method in sorted(tests(), key=lambda t: (-t[0], t[1], t[2] or "")):
        group = min(result, key=lambda g: g[0])
        group[0] += weight
        group[1].setdefault(name, []).append(method)
    return result


number, size = int(sys.argv[1]), int(sys.argv[2])
print(",".join(name if None in methods else f"{name}#{'+'.join(methods)}" for name, methods in groups(size)[number - 1][1].items()))
