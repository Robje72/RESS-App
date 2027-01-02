#!/usr/bin/env python3
"""Handleiding (app/src/main/assets/handleiding/<taal>.txt) en readme's (README*.md) van de app bijwerken en controleren.

  python3 tools/documentatie.py             controleert alles
  python3 tools/documentatie.py --build 83  zet het buildnummer in de vijf readme's en controleert daarna

Nederlands is de basis. De controle vergelijkt elke andere taal met het Nederlands: dezelfde onderdelen in dezelfde volgorde, evenveel
alinea's en stappen, dezelfde vetgedrukte schermwoorden en dezelfde links. Die schermwoorden en alle pagina's met een ? moeten in de code van
de app staan, elke link moet ergens heen gaan en elke pagina heeft een afbeelding in handleiding/beeld.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LANGS = ["nl", "en", "de", "fr", "es"]
READMES = {"en": "README.md", "nl": "README.nl.md", "de": "README.de.md", "fr": "README.fr.md", "es": "README.es.md"}
CODE = ROOT / "app/src/main/java/com/victronapp"
BUILD = re.compile(r"<!--build-->(\d+)<!--/build-->")
BOLD = re.compile(r"\*\*(.+?)\*\*")
LINK = re.compile(r"\[.+?\]\(([a-z:.]+)\)")
PICTURES = ROOT / "app/src/main/assets/handleiding/beeld"
VERSION = (ROOT / "tools/versie.txt").read_text(encoding="utf-8").strip()
NO_PICTURE = {"sturing", "rollen", "widgets"}  # alleen tekst; rollen toont een tabel met de rechten van dat moment
errors = []


def manual(lang):
    rows = []
    path = ROOT / f"app/src/main/assets/handleiding/{lang}.txt"
    for nr, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        f = [x.strip() for x in line.split(" | ", 2)]
        want = 2 if f[0].startswith(("ui.", "d.", "r.")) else 3
        if len(f) != want or not all(f):
            errors.append(f"{path.name}:{nr}: verwacht {want} velden, gescheiden door ' | '")
        if line.count("**") % 2:
            errors.append(f"{path.name}:{nr}: een ** staat open")
        rows.append((f[0], f[-1]))
    keys = [k for k, _ in rows]
    for k in sorted({k for k in keys if keys.count(k) > 1}):
        errors.append(f"{path.name}: {k} staat er dubbel in")
    return rows


def check_manual():
    base = manual("nl")
    for lang in LANGS[1:]:
        other = manual(lang)
        if [k for k, _ in other] != [k for k, _ in base]:
            a, b = {k for k, _ in base}, {k for k, _ in other}
            errors.append(f"{lang}.txt: andere onderdelen dan nl.txt (mist {sorted(a - b)}, extra {sorted(b - a)}, of andere volgorde)")
            continue
        for (key, nl), (_, text) in zip(base, other):
            if nl.count(" // ") != text.count(" // "):
                errors.append(f"{lang}.txt: {key} heeft een ander aantal alinea's of stappen dan nl.txt")
            # Vet is een woord op het scherm; de app is Nederlands, dus dat woord is in elke taal hetzelfde
            if set(BOLD.findall(nl)) != set(BOLD.findall(text)):
                errors.append(f"{lang}.txt: {key} heeft andere vette woorden: {sorted(set(BOLD.findall(nl)) ^ set(BOLD.findall(text)))}")
            if sorted(LINK.findall(nl)) != sorted(LINK.findall(text)):
                errors.append(f"{lang}.txt: {key} heeft andere links dan nl.txt")
    code = "\n".join(p.read_text(encoding="utf-8") for p in sorted(CODE.rglob("*.kt")))
    low = code.lower()
    outside = {"MQTT on LAN", "Cerbo ✓"}  # een schakelaar op de Cerbo, en een tekst die de app samenstelt
    for key, nl in base:
        for word in BOLD.findall(nl):
            if word.lower() not in low and word not in outside:
                errors.append(f"nl.txt: {key}: '{word}' staat nergens in de app")
    pages = {k[2:] for k, _ in base if k.startswith("p.") and k.count(".") == 1}
    keys = {k for k, _ in base}
    roles = (CODE / "ui/ManualRoles.kt").read_text(encoding="utf-8")
    in_app = set(re.findall(r'"([a-z]+)"', re.search(r"ROLE_PAGES = listOf\((.+?)\)", roles).group(1)))
    for page in sorted(in_app - pages):
        errors.append(f"ManualRoles.kt: pagina '{page}' staat niet in de handleiding")
    for key, nl in base:
        for link in LINK.findall(nl):
            if link[4:] not in in_app if link.startswith("app:") else link not in keys and f"p.{link}" not in keys:
                errors.append(f"nl.txt: {key}: link '{link}' gaat nergens heen")
    # Zinnen per rol: elke sleutel in rules() heeft een tekst r.…, en andersom
    used = set(re.findall(r'"([a-z]+)"', roles[roles.index("fun RoleRights.rules"):roles.index("fun RoleRights.appPages")])) - pages
    for key in sorted(used ^ {k[2:] for k in keys if k.startswith("r.")}):
        errors.append(f"r.{key} staat niet in nl.txt of wordt niet gebruikt in ManualRoles.kt")
    for page in sorted(pages - NO_PICTURE):
        if not (PICTURES / f"{page}.png").exists():
            errors.append(f"handleiding/beeld/{page}.png ontbreekt")
    for picture in PICTURES.glob("*"):
        if re.sub(r"[2-4]$", "", picture.stem) not in pages:
            errors.append(f"handleiding/beeld/{picture.name} hoort bij geen pagina")
    for name in ("MainScreen.kt", "RessScreen.kt", "LockScreen.kt"):
        for line in (CODE / "ui" / name).read_text(encoding="utf-8").splitlines():
            if "app.manual = " in line or "val RESS_PAGES" in line:
                for page in re.findall(r'"([a-z]+)"', line):
                    if page not in pages:
                        errors.append(f"{name}: pagina '{page}' staat niet in de handleiding")
    ui = {k[3:] for k, _ in base if k.startswith("ui.")}
    for word in re.findall(r'\bui\("([a-z]+)"\)', code):
        if word not in ui:
            errors.append(f"nl.txt: ui.{word} ontbreekt")


def shape(text):
    """Wat in elke taal gelijk moet zijn: kopniveaus, afbeeldingen, tabelrijen, buildnummers."""
    lines = text.splitlines()
    return {
        "koppen": [re.match(r"#+", x).group() for x in lines if re.match(r"#+ ", x)],
        "afbeeldingen": re.findall(r'src="([^"]+)"', text),
        "tabelrijen": sum(x.startswith("|") for x in lines),
        "opsommingen": sum(bool(re.match(r"\s*(-|\d+\.) ", x)) for x in lines),
        "buildnummers": BUILD.findall(text),
    }


def anchor(title):
    title = re.sub(r"[^\w\s-]", "", title.lower().replace("*", ""))
    return title.strip().replace(" ", "-")


def check_readmes():
    texts = {}
    for lang, name in READMES.items():
        path = ROOT / name
        if not path.exists():
            errors.append(f"{name} ontbreekt")
            continue
        texts[lang] = path.read_text(encoding="utf-8")
        for link in re.findall(r"\]\(([^)#:]+)\)", re.sub(r"`[^`]*`", "", texts[lang])) + re.findall(r'src="([^"]+)"', texts[lang]):
            if not (ROOT / link).exists():
                errors.append(f"{name}: {link} bestaat niet")
        titles = {anchor(m) for m in re.findall(r"^#+ (.+)$", texts[lang], re.M)}
        for link in re.findall(r"\]\(#([^)]+)\)", texts[lang]):
            if link not in titles:
                errors.append(f"{name}: hoofdstuk #{link} bestaat niet")
        listed = re.search(r"^\| (\d+) \|", texts[lang], re.M)
        if BUILD.findall(texts[lang])[:1] != ([listed.group(1)] if listed else []):
            errors.append(f"{name}: het buildnummer en de bovenste regel van de laatste wijzigingen verschillen")
        if f"{VERSION} · Build <!--build-->" not in texts[lang]:
            errors.append(f"{READMES[lang]}: de versienaam uit tools/versie.txt ({VERSION}) staat niet voor het buildnummer")
        if not BUILD.search(texts[lang]):
            errors.append(f"{name}: het buildnummer ontbreekt")
    if "nl" in texts:
        want = shape(texts["nl"])
        for lang, text in texts.items():
            for part, value in shape(text).items():
                if value != want[part]:
                    errors.append(f"{READMES[lang]}: {part} anders dan in {READMES['nl']}: {value} / {want[part]}")


def check_history():
    """De builds van de README staan ook in docs/wijzigingen.md."""
    path = ROOT / "docs/wijzigingen.md"
    history = path.read_text(encoding="utf-8").splitlines() if path.exists() else []
    for row in re.findall(r"^\| \d+ \|.*$", (ROOT / READMES["nl"]).read_text(encoding="utf-8"), re.M):
        if not any(x.startswith(row[:row.index("|", 1) + 1]) for x in history):
            errors.append(f"docs/wijzigingen.md: build {row.split('|')[1].strip()} ontbreekt")


def main():
    args = sys.argv[1:]
    if args[:1] == ["--build"] and len(args) == 2 and args[1].isdigit():
        for name in READMES.values():
            path = ROOT / name
            path.write_text(BUILD.sub(f"<!--build-->{args[1]}<!--/build-->", path.read_text(encoding="utf-8")), encoding="utf-8")
    elif args:
        sys.exit(__doc__)
    check_manual()
    check_readmes()
    check_history()
    if errors:
        print("\n".join(errors))
        sys.exit(1)
    print("Handleiding en readme's zijn in orde.")


if __name__ == "__main__":
    main()
