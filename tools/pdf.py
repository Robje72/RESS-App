#!/usr/bin/env python3
"""Readme en handleiding als pdf, standaard in het Nederlands en het Engels (afspraak met RoboSoftNL, 31 dec. 2026: bij elke build delen).

  python3 tools/pdf.py --build 89 --uit MAP                       vier pdf's: readme en handleiding, nl en en
  python3 tools/pdf.py --build 90 --tijd 2027-01-02_1030 --uit MAP

De teksten en afbeeldingen komen uit de repository zelf, de tabel met rechten uit ui/ManualRoles.kt.
Nodig: pandoc, node en Playwright met Chromium.
"""
import argparse
import html
import re
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets/handleiding"
ROLES = (ROOT / "app/src/main/java/com/victronapp/ui/ManualRoles.kt").read_text(encoding="utf-8")
README = {"en": "README.md", "nl": "README.nl.md", "de": "README.de.md", "fr": "README.fr.md", "es": "README.es.md"}
INTRO = {
    "nl": "Dit is de handleiding die ook in de app zit. Een blauw woord is een link naar de uitleg daarvan. De afbeeldingen tonen voorbeeldgegevens.",
    "en": "This is the same manual as in the app. A blue word links to its explanation. The app itself is in Dutch, so words you see on screen are given in Dutch, "
          "in bold, with their meaning. The pictures show example data.",
}
CONTENTS = {"nl": "Inhoud", "en": "Contents"}
CSS = """@page{size:A4;margin:16mm 15mm 18mm}
body{font:10.5pt/1.5 "Liberation Sans",Arial,sans-serif;color:#1b2430;max-width:none;margin:0;padding:0;hyphens:manual}
h1{font-size:22pt;line-height:1.15;margin:0 0 8pt}h2{font-size:16pt;margin:20pt 0 6pt;border-bottom:1px solid #d5dbe3;padding-bottom:3pt}
h3{font-size:12.5pt;margin:14pt 0 4pt}h4{font-size:10.5pt;margin:9pt 0 1pt}h1,h2,h3,h4{break-after:avoid;color:#10233d}p{margin:0 0 5pt}
table{border-collapse:collapse;width:100%;margin:6pt 0 10pt;font-size:9.5pt;display:table}tr{break-inside:avoid}
th,td{border:1px solid #cfd6df;padding:4pt 6pt;text-align:left;vertical-align:top;overflow-wrap:break-word}th{background:#eef2f7;white-space:nowrap}
code{font-family:"Liberation Mono",monospace;font-size:9pt;background:#f1f4f8;padding:0 2pt;overflow-wrap:anywhere}pre{background:#f1f4f8;padding:7pt;white-space:pre-wrap}
blockquote{margin:8pt 0;padding:4pt 10pt;border-left:3px solid #f59e0b;background:#fff8eb;color:inherit}
img{border-radius:8px;margin:4pt 6pt 4pt 0;height:auto}img[width="210"]{width:158px}a{color:#1a5fb4;text-decoration:none}hr{display:none}
.deel{break-before:page}.toc{columns:2;column-gap:12mm}.toc p{margin:0 0 2pt}.toc b{display:block;margin-top:6pt}
.beeld{float:right;margin:0 0 8pt 12pt}.beeld img{display:block;width:200px;margin:0 0 6pt}.pagina{display:flow-root}.item{break-inside:avoid}
.rollen{font-size:9.5pt;background:#f4f7fb;padding:5pt 8pt;margin:4pt 0 6pt;display:flow-root}ol{margin:2pt 0 6pt;padding-left:16pt}"""


def readme(lang):
    t = (ROOT / README[lang]).read_text(encoding="utf-8")
    t = t[t.index("# RESS"):]  # zonder de regel met talen
    t = re.sub(r"<!--/?build-->", "", t)
    t = re.sub(r'src="(?!http)', f'src="file://{ROOT}/', t)
    parts = re.split(r"(`[^`]*`)", t)  # voorbeelden tussen `` niet aanpassen
    for i in range(0, len(parts), 2):
        parts[i] = re.sub(r"\]\((?!http|#|mailto)([^)]+)\)", rf"](https://github.com/Robje72/RESS-App/blob/build-{args.build}/\1)", parts[i])
    h = subprocess.run(["pandoc", "-f", "gfm", "-t", "html5"], input="".join(parts), capture_output=True, text=True, check=True).stdout
    return re.sub(r'<table style="[^"]*"', "<table", re.sub(r"<colgroup>.*?</colgroup>", "", h, flags=re.S))


def rights(name, value):
    """Leest een van de twee when-blokken in ManualRoles.kt: pagina -> (beheerder, gebruiker, gast)."""
    block = ROLES[ROLES.index(f"fun RoleRights.{name}("):].split("\n}", 1)[0]
    out = {}
    for line in block.splitlines()[1:]:
        m = re.match(r"\s*(.+?) -> (.+)", line)
        if not m:
            continue
        vals = re.findall(value, m[2])
        if "if (" in m[2]:
            who = 1 if "(admin)" in m[2] else 2 if "(role.canControl)" in m[2] else None
            if who is None or len(vals) != 2:
                raise SystemExit(f"ManualRoles.kt is veranderd, pas tools/pdf.py aan: {line.strip()}")
            row = [vals[0] if i < who else vals[1] for i in range(3)]
        else:
            row = [vals[0] if vals else None] * 3
        for page in re.findall(r'"(\w+)"', m[1]) or ["else"]:
            out[page] = row
    return out


def text(s):
    s = html.escape(s, quote=False)
    s = re.sub(r"\[(.+?)\]\((?:app:)?([a-z.]+)\)", lambda m: f'<a href="#{m[2] if m[2][:2] in ("s.", "m.") else "p." + m[2]}">{m[1]}</a>', s)
    return re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", s)


def manual(lang):
    ui, groups, steps, messages = {}, [], [], []
    for line in (ASSETS / f"{lang}.txt").read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        f = [x.strip() for x in line.split(" | ", 2)]
        key, title, body = f[0], f[1], [p for p in (f[2] if len(f) > 2 else "").split(" // ") if p]
        if key.startswith(("ui.", "r.")):
            ui[key] = title
        elif key.startswith("d."):
            groups.append((title, []))
        elif key.startswith("s."):
            steps.append((key, title, body))
        elif key.startswith("m."):
            messages.append((key, title, body))
        elif key.count(".") == 1:
            groups[-1][1].append((key, title, body, []))
        else:
            groups[-1][1][-1][3].append((key, title, body))
    access, rules = rights("access", r"Access\.(\w+)"), rights("rules", r'"(\w+)"')
    roles = [ui[f"ui.rol.{r}"] for r in ("admin", "user", "guest")]
    can = {"NONE": "niet", "VIEW": "zien", "CONTROL": "bedienen"}

    def paras(body):
        return "".join(f"<p>{text(p)}</p>" for p in body)

    def table():
        rows = f"<tr><th></th>{''.join(f'<th>{r}</th>' for r in roles)}</tr>"
        titles = {k[2:]: t for _, ps in groups for k, t, _, _ in ps}
        for p in re.findall(r'"(\w+)"', re.search(r"val ROLE_PAGES = listOf\((.+?)\)", ROLES)[1]):
            cells = [ui["ui.kan." + can[a]] for a in access.get(p, access["else"])]
            if p == "set":  # alleen het blok Profiel, zoals in de app
                cells[1:] = [ui["ui.kan.profiel"]] * 2
            rows += f'<tr><td><a href="#p.{p}">{titles[p]}</a></td>{"".join(f"<td>{c}</td>" for c in cells)}</tr>'
        return f"<table>{rows}</table>"

    toc = "".join(f"<b>{g}</b>" + "".join(f'<p><a href="#{k}">{t}</a></p>' for k, t, _, _ in ps) for g, ps in groups)
    for name, items in (("stappen", steps), ("meldingen", messages)):
        toc += f"<b>{ui['ui.' + name]}</b>" + "".join(f'<p><a href="#{k}">{text(t)}</a></p>' for k, t, _ in items)
    out = f"<h1>RESS – {ui['ui.handleiding']}</h1><p>{label}</p><p>{INTRO[lang]}</p><h2>{CONTENTS[lang]}</h2><div class='toc'>{toc}</div>"
    for g, ps in groups:
        out += f"<h2 class='deel'>{g}</h2>"
        for key, title, body, items in ps:
            p = key[2:]
            pics = "".join(f'<img src="file://{ASSETS}/beeld/{n}.png">' for n in (p, p + "2", p + "3", p + "4") if (ASSETS / f"beeld/{n}.png").exists())
            out += f"<section class='pagina'><h3 id='{key}'>{title}</h3>" + (f"<div class='beeld'>{pics}</div>" if pics else "") + paras(body)
            row = rules.get(p)
            if row and row[0]:
                out += f"<div class='rollen'><b>{ui['ui.rollen']}</b><br>" + "<br>".join(f"<b>{r}</b>: {ui['r.' + k]}" for r, k in zip(roles, row)) + "</div>"
            if p == "rollen":
                out += table()
            out += "".join(f"<div class='item'><h4 id='{k}'>{text(t)}</h4>{paras(b)}</div>" for k, t, b in items) + "</section>"
    out += f"<h2 class='deel'>{ui['ui.stappen']}</h2>"
    out += "".join(f"<div class='item'><h3 id='{k}'>{text(t)}</h3><ol>{''.join(f'<li>{text(p)}</li>' for p in b)}</ol></div>" for k, t, b in steps)
    out += f"<h2 class='deel'>{ui['ui.meldingen']}</h2><p>{text(ui['ui.meldinguitleg'])}</p>"
    out += "".join(f"<div class='item'><h4 id='{k}'>{text(t)}</h4>{paras(b)}</div>" for k, t, b in messages)
    return out


JS = """const {chromium}=require('playwright');(async()=>{const b=await chromium.launch();let bad=0;for(const [src,dst,foot] of JSON.parse(process.argv[2])){
const p=await b.newPage();await p.goto('file://'+src,{waitUntil:'load'});
const r=await p.evaluate(()=>({img:[...document.images].filter(i=>!i.naturalWidth).map(i=>i.src),link:[...document.querySelectorAll('a[href^="#"]')].map(a=>decodeURIComponent(a.getAttribute('href').slice(1))).filter(i=>!document.getElementById(i))}));
if(r.img.length||r.link.length){bad=1;console.log(dst,'afbeelding of link klopt niet:',r)}
await p.pdf({path:dst,format:'A4',printBackground:true,preferCSSPageSize:true,displayHeaderFooter:true,headerTemplate:'<span></span>',footerTemplate:
'<div style="font-size:8px;width:100%;padding:0 15mm;color:#667;display:flex;justify-content:space-between"><span>'+foot+'</span><span><span class="pageNumber"></span> / <span class="totalPages"></span></span></div>'});
await p.close();console.log(dst)}await b.close();process.exit(bad)})()"""

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("--build", type=int, required=True)
ap.add_argument("--versie", default=(ROOT / "tools/versie.txt").read_text(encoding="utf-8").strip(), help="versienaam, standaard uit tools/versie.txt")
ap.add_argument("--tijd", default="", help="datum en tijdstip van bouwen, Nederlandse tijd: JJJJ-MM-DD_UUMM")
ap.add_argument("--uit", type=Path, required=True)
args = ap.parse_args()
label = f"{args.versie} · Build {args.build}" if args.versie else f"App build {args.build}"
args.uit.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
    import json
    jobs = []
    for lang in ("nl", "en"):
        for kind, make in (("readme", readme), ("handleiding", manual)):
            src = Path(tmp) / f"{kind}-{lang}.html"
            title = f"RESS, {kind if lang == 'nl' or kind == 'readme' else 'manual'}, {label}"
            src.write_text(f'<!DOCTYPE html><html lang="{lang}"><head><meta charset="utf-8"><title>{title}</title><style>{CSS}</style></head><body>{make(lang)}</body></html>', encoding="utf-8")
            # Vorm van RoboSoftNL (31 dec. 2026): RESS-App_Pre-release-1.0.0_build90_JJJJ-MM-DD_UUMM_readme_NL.pdf, taalcodes in hoofdletters
            name = "_".join(x for x in ("RESS-App", re.sub(r"\s+", "-", args.versie.strip()), f"build{args.build}", args.tijd, kind, lang.upper()) if x) + ".pdf"
            jobs.append([str(src), str((args.uit / name).resolve()), f"RESS, {label}"])
    js = Path(tmp) / "pdf.js"
    js.write_text(JS, encoding="utf-8")
    raise SystemExit(subprocess.run(["node", str(js), json.dumps(jobs)]).returncode)
