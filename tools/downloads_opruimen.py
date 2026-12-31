"""Wist oude downloads (releases) van de app en laat de nieuwste 10 staan.

Alleen na toestemming van RoboSoftNL, elke keer opnieuw (RoboSoftNL, 30 dec. 2026). Draait daarom nooit vanzelf bij een build:
start de workflow "Oude downloads wissen" met de hand. Zonder --wis laat het script alleen zien wat er weg zou gaan.
De tags blijven staan, dus de broncode van elke build blijft bewaard.
"""
import argparse
import json
import re
import subprocess
import sys

HOUDEN = 10


def gh(*args):
    return subprocess.run(["gh", "api", *args], check=True, capture_output=True, text=True).stdout


def releases(repo):
    rows, page = [], 1
    while True:
        part = json.loads(gh(f"repos/{repo}/releases?per_page=100&page={page}"))
        rows += part
        if len(part) < 100:
            return rows
        page += 1


def verdeel(rows):
    """(blijven, weg), nieuwste build eerst. Alleen uitgebrachte builds met een APK tellen mee; al het andere blijft staan."""
    builds = {}
    for r in rows:
        m = re.fullmatch(r"build-(\d+)", r["tag_name"])
        if m and not r["draft"] and any(a["name"].endswith(".apk") and a["state"] == "uploaded" for a in r["assets"]):
            builds[int(m[1])] = r["id"]
    volgorde = sorted(builds.items(), reverse=True)
    return volgorde[:HOUDEN], volgorde[HOUDEN:]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--repo", required=True)
    p.add_argument("--wis", action="store_true")
    p.add_argument("--tot", type=int, help="hoogste build die weg mag; moet kloppen met de lijst waarvoor toestemming is gegeven")
    a = p.parse_args()
    blijven, weg = verdeel(releases(a.repo))
    print("Blijven:", *(n for n, _ in blijven))
    print(f"Weg ({len(weg)}):", *(n for n, _ in weg))
    if not a.wis or not weg:
        return
    if len(blijven) != HOUDEN or a.tot != weg[0][0]:
        sys.exit(f"Gestopt, er is niets gewist: verwacht tot en met build {a.tot}, de lijst begint bij build {weg[0][0]}.")
    for _, rid in weg:
        gh("-X", "DELETE", f"repos/{a.repo}/releases/{rid}")
    over, rest = verdeel(releases(a.repo))
    print("Nu over:", *(n for n, _ in over + rest))
    if rest or [n for n, _ in over] != [n for n, _ in blijven]:
        sys.exit("De lijst klopt niet met wat er had moeten blijven.")


if __name__ == "__main__":
    main()
