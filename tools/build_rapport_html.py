#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Genere docs/rapport.html autonome a partir de docs/rapport.md.

- Toutes les images referencees (![legende](chemin_relatif_a_docs)) sont integrees
  en data:image/png;base64,... : aucune ressource externe n'est necessaire.
- Conventions simples dans rapport.md :
    [TOC]        -> table des matieres automatique (titres ## et ###)
    [PAGEBREAK]  -> saut de page a l'impression
    :::type Titre ... :::  -> encadre (types : note, warn, ok, key, cover)
- Aucune dependance tierce : bibliotheque standard Python 3 uniquement.

Utilisation : python tools/build_rapport_html.py
"""

import base64
import html
import re
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
SRC_MD = DOCS / "rapport.md"
OUT_HTML = DOCS / "rapport.html"


def inline(text: str) -> str:
    """Applique le formatage en ligne Markdown (code, gras, italique, liens)."""
    codes = []

    def keep_code(m):
        codes.append("<code>" + html.escape(m.group(1), quote=False) + "</code>")
        return f"\x00CODE{len(codes) - 1}\x00"

    text = re.sub(r"`([^`]+)`", keep_code, text)
    text = html.escape(text, quote=False)
    text = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", text)
    text = re.sub(r"(?<!\w)\*([^*\n]+?)\*(?!\w)", r"<em>\1</em>", text)
    text = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", r'<a href="\2">\1</a>', text)

    def restore_code(m):
        return codes[int(m.group(1))]

    return re.sub(r"\x00CODE(\d+)\x00", restore_code, text)


def split_row(line: str):
    s = line.strip()
    if s.startswith("|"):
        s = s[1:]
    if s.endswith("|") and not s.endswith("\\|"):
        s = s[:-1]
    cells = re.split(r"(?<!\\)\|", s)
    return [c.strip().replace("\\|", "|") for c in cells]


def parse_align(sep_cells):
    aligns = []
    for c in sep_cells:
        c = c.strip()
        left = c.startswith(":")
        right = c.endswith(":")
        if left and right:
            aligns.append("center")
        elif right:
            aligns.append("right")
        else:
            aligns.append("left")
    return aligns


def img_to_data_uri(rel_path: str) -> tuple[str, Path]:
    p = (DOCS / rel_path).resolve()
    if not p.is_file():
        raise FileNotFoundError(f"Image introuvable pour rapport.html : {p}")
    ext = p.suffix.lower()
    mime = {".png": "image/png", ".jpg": "image/jpeg", ".jpeg": "image/jpeg",
            ".gif": "image/gif", ".svg": "image/svg+xml"}.get(ext)
    if not mime:
        raise ValueError(f"Format d'image non prevu : {p}")
    b64 = base64.b64encode(p.read_bytes()).decode("ascii")
    return f"data:{mime};base64,{b64}", p


def png_ratio(p: Path) -> float:
    """Renvoie hauteur/largeur d'un PNG via son entete IHDR (stdlib uniquement)."""
    header = p.read_bytes()[:24]
    if header[:8] == b"\x89PNG\r\n\x1a\n":
        w, h = struct.unpack(">II", header[16:24])
        if w > 0:
            return h / w
    return 0.7


def convert_lines(lines: list[str], embed_counter: list[int]) -> str:
    out = []
    i = 0
    n = len(lines)

    def is_special(idx: int) -> bool:
        s = lines[idx].strip()
        if not s:
            return True
        if s.startswith("#") or s.startswith("```") or s.startswith("|") or s.startswith(">"):
            return True
        if re.match(r"^\s*([-*]|\d+\.)\s+", s):
            return True
        if s.startswith(":::") or s in ("[TOC]", "[PAGEBREAK]", "---"):
            return True
        if re.match(r"^\s*!\[.*?\]\([^)\s]+\)\s*$", s):
            return True
        return False

    while i < n:
        raw = lines[i]
        s = raw.strip()
        if not s:
            i += 1
            continue

        # Fenced code block
        if s.startswith("```"):
            lang = s[3:].strip()
            code_lines = []
            i += 1
            while i < n and not lines[i].strip().startswith("```"):
                code_lines.append(lines[i])
                i += 1
            i += 1  # skip closing ```
            cls = f' class="codeblock lang-{html.escape(lang)}"' if lang else ' class="codeblock"'
            out.append(f"<pre{cls}><code>{html.escape(chr(10).join(code_lines))}</code></pre>")
            continue

        # Container :::type Titre ... :::
        if s.startswith(":::") and s != ":::":
            head = s[3:].strip().split(" ", 1)
            kind = head[0].strip().lower()
            if kind not in ("note", "warn", "ok", "key", "cover"):
                kind = "note"
            title = head[1].strip() if len(head) > 1 else ""
            inner = []
            i += 1
            while i < n and lines[i].strip() != ":::":
                inner.append(lines[i])
                i += 1
            i += 1  # skip closing :::
            inner_html = convert_lines(inner, embed_counter)
            if kind == "cover":
                out.append(f'<section class="cover">{inner_html}</section>')
            else:
                t_html = f'<div class="encadre-titre">{inline(title)}</div>' if title else ""
                out.append(f'<div class="encadre encadre-{kind}">{t_html}{inner_html}</div>')
            continue

        # Horizontal rule
        if s == "---":
            out.append("<hr/>")
            i += 1
            continue

        # Page break
        if s == "[PAGEBREAK]":
            out.append('<div class="page-break"></div>')
            i += 1
            continue

        # TOC placeholder (replaced in post-pass)
        if s == "[TOC]":
            out.append("@@TOC_PLACEHOLDER@@")
            i += 1
            continue

        # Headings
        m_h = re.match(r"^(#{1,4})\s+(.+)$", s)
        if m_h:
            level = len(m_h.group(1))
            title_txt = m_h.group(2).strip()
            anchor = f"sec-{len(out)}"
            out.append(f'<h{level} id="{anchor}" data-toc-level="{level}">{inline(title_txt)}</h{level}>')
            i += 1
            continue

        # Standalone image -> figure with base64 image
        m_img = re.match(r"^\s*!\[(.*?)\]\(([^)\s]+)\)\s*$", raw)
        if m_img:
            alt = m_img.group(1).strip()
            rel = m_img.group(2).strip()
            data_uri, abs_p = img_to_data_uri(rel)
            if rel.replace("\\", "/").startswith("captures/"):
                ratio = png_ratio(abs_p)
                size_cls = "wide" if ratio < 0.75 else ("tall" if ratio >= 0.92 else "mid")
                fig_cls = f"capture-fig {size_cls}"
            else:
                fig_cls = "uml-fig"
            out.append(
                f'<figure class="{fig_cls}">'
                f'<img src="{data_uri}" alt="{html.escape(re.sub(r"[*`]", "", alt), quote=True)}" />'
                f'<figcaption>{inline(alt)}</figcaption></figure>'
            )
            embed_counter[0] += 1
            i += 1
            continue

        # Table
        if s.startswith("|"):
            table_lines = []
            while i < n and lines[i].strip().startswith("|"):
                table_lines.append(lines[i].strip())
                i += 1
            if len(table_lines) >= 2 and re.match(r"^[\s:|-]+\|?$", table_lines[1]):
                headers = split_row(table_lines[0])
                aligns = parse_align(split_row(table_lines[1]))
                rows = [split_row(r) for r in table_lines[2:]]
                th = []
                for j, h in enumerate(headers):
                    a = aligns[j] if j < len(aligns) else "left"
                    th.append(f'<th style="text-align:{a}">{inline(h)}</th>')
                tr_html = []
                for r in rows:
                    tds = []
                    for j in range(len(headers)):
                        val = r[j] if j < len(r) else ""
                        a = aligns[j] if j < len(aligns) else "left"
                        tds.append(f'<td style="text-align:{a}">{inline(val)}</td>')
                    tr_html.append("<tr>" + "".join(tds) + "</tr>")
                out.append(
                    '<table><thead><tr>' + "".join(th) + "</tr></thead><tbody>"
                    + "".join(tr_html) + "</tbody></table>"
                )
            else:
                out.append("<p>" + inline(" ".join(table_lines)) + "</p>")
            continue

        # Blockquote
        if s.startswith(">"):
            bq = []
            while i < n and lines[i].strip().startswith(">"):
                bq.append(lines[i].strip()[1:].strip())
                i += 1
            out.append("<blockquote>" + "<br/>".join(inline(x) for x in bq if x) + "</blockquote>")
            continue

        # Lists (flat + one indentation level of 2 spaces)
        m_ul = re.match(r"^(\s*)[-*]\s+(.+)$", raw)
        m_ol = re.match(r"^(\s*)\d+\.\s+(.+)$", raw)
        if m_ul or m_ol:
            ordered = m_ol is not None
            tag = "ol" if ordered else "ul"
            items = []
            while i < n:
                mm = re.match(r"^(\s*)(\d+\.|[-*])\s+(.+)$", lines[i])
                if not mm:
                    break
                indent = len(mm.group(1))
                txt = inline(mm.group(3))
                cur_ordered = mm.group(2).endswith(".")
                if cur_ordered != ordered:
                    break
                if indent >= 2:
                    items.append(("sub", txt))
                else:
                    items.append(("top", txt))
                i += 1
            lis = []
            open_sub = False
            for kind, txt in items:
                if kind == "sub":
                    if not open_sub:
                        lis.append(f'<ul class="sublist">')
                        open_sub = True
                    lis.append(f"<li>{txt}</li>")
                else:
                    if open_sub:
                        lis.append("</ul>")
                        open_sub = False
                    lis.append(f"<li>{txt}</li>")
            if open_sub:
                lis.append("</ul>")
            out.append(f"<{tag}>" + "".join(lis) + f"</{tag}>")
            continue

        # Raw HTML passthrough (handles multi-line <div>...</div> blocks)
        if s.startswith("<") and s.endswith(">"):
            block = [raw]
            i += 1
            if s.lower().startswith("<div") and "</div>" not in s.lower():
                while i < n and "</div>" not in lines[i].lower():
                    block.append(lines[i])
                    i += 1
                if i < n:
                    block.append(lines[i])
                    i += 1
            out.append("\n".join(block))
            continue

        # Paragraph
        para = [s]
        i += 1
        while i < n and not is_special(i):
            para.append(lines[i].strip())
            i += 1
        out.append("<p>" + inline(" ".join(para)) + "</p>")

    return "\n".join(out)


CSS = """
@page {
  size: A4 portrait;
  margin: 15mm 13mm 16mm 13mm;
  @bottom-left {
    content: "SmartParking Connect — ENSAM Master BDIoT — Rapport de projet";
    font-family: "Segoe UI", Arial, sans-serif;
    font-size: 7.5pt;
    color: #64748b;
  }
  @bottom-right {
    content: "Page " counter(page) " / " counter(pages);
    font-family: "Segoe UI", Arial, sans-serif;
    font-size: 7.5pt;
    color: #64748b;
  }
}
* { box-sizing: border-box; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
html { background: #e2e8f0; }
hr { border: none; border-top: 1px solid #cbd5e1; margin: 12px 0; }
body {
  font-family: "Segoe UI", Calibri, Arial, sans-serif;
  font-size: 9.5pt; line-height: 1.34; color: #1e293b;
  max-width: 210mm; margin: 0 auto; background: #ffffff;
  padding: 12mm 13mm;
}
@media print {
  html, body { background: #ffffff; margin: 0; padding: 0; width: auto; max-width: none; }
}
h1, h2, h3, h4 { color: #0f2d52; break-after: avoid; page-break-after: avoid; line-height: 1.22; }
h1 { font-size: 16.5pt; border-bottom: 2.5px solid #1e3a5f; padding-bottom: 4px; margin: 12px 0 9px 0; }
h2 { font-size: 13pt; border-bottom: 1.5px solid #94a3b8; padding-bottom: 2px; margin: 14px 0 6px 0; }
h3 { font-size: 10.8pt; color: #1e3a5f; margin: 10px 0 4px 0; }
h4 { font-size: 10pt; margin: 8px 0 3px 0; }
p { margin: 4px 0 6px 0; text-align: left; }
ul, ol { margin: 4px 0 6px 0; padding-left: 18px; }
li { margin: 1.8px 0; }
ul.sublist { margin: 1px 0 1px 10px; font-size: 9.2pt; }
code {
  font-family: Consolas, "Courier New", monospace;
  font-size: 0.88em; background: #eef2f7; color: #0f2d52;
  padding: 1px 3px; border-radius: 3px; overflow-wrap: anywhere;
}
pre.codeblock {
  font-family: Consolas, "Courier New", monospace;
  font-size: 8.2pt; line-height: 1.3;
  background: #f8fafc; border: 1px solid #cbd5e1; border-left: 4px solid #1e3a5f;
  padding: 8px 10px; margin: 8px 0 10px 0;
  white-space: pre-wrap; overflow-wrap: anywhere; word-break: break-word;
  color: #0f172a;
}
pre.codeblock code { background: transparent; padding: 0; font-size: inherit; color: inherit; }
table {
  width: 100%; border-collapse: collapse; margin: 6px 0 9px 0; font-size: 8.2pt;
  line-height: 1.26; table-layout: auto;
}
thead { display: table-header-group; }
tr { break-inside: avoid; page-break-inside: avoid; }
th {
  background: #1e3a5f; color: #ffffff; font-weight: bold;
  border: 1px solid #334155; padding: 4px 5px; vertical-align: middle;
}
td { border: 1px solid #cbd5e1; padding: 3.5px 5px; vertical-align: top; overflow-wrap: anywhere; }
tbody tr:nth-child(even) td { background: #f8fafc; }
blockquote {
  margin: 8px 0; padding: 7px 11px; border-left: 4px solid #2563eb;
  background: #eff6ff; color: #1e3a8a; break-inside: avoid;
}
a { color: #1d4ed8; text-decoration: none; }
.page-break { break-after: page; page-break-after: always; height: 0; }
figure {
  margin: 10px auto 15px auto; text-align: center;
  break-inside: avoid; page-break-inside: avoid;
}
figure.capture-fig { border: 1px solid #cbd5e1; padding: 4px 5px 3px 5px; margin: 6px auto 8px auto; background: #ffffff; }
figure.capture-fig.wide img { display: block; margin: 0 auto; width: 100%; max-height: 98mm; object-fit: contain; }
figure.capture-fig.mid img { display: block; margin: 0 auto; max-width: 100%; max-height: 104mm; width: auto; height: auto; }
figure.capture-fig.tall img { display: block; margin: 0 auto; max-width: 100%; max-height: 142mm; width: auto; height: auto; }
figure.uml-fig img { display: block; margin: 0 auto; max-width: 100%; max-height: 235mm; width: auto; height: auto; }
figcaption {
  font-size: 8.3pt; color: #334155; line-height: 1.28; text-align: left;
  margin-top: 4px; padding: 3px 2px 0 2px; border-top: 1px dashed #e2e8f0;
}
figure.uml-fig figcaption { border-top: none; text-align: center; font-size: 8.8pt; }
.encadre { margin: 7px 0 9px 0; padding: 6px 9px; border: 1px solid; border-radius: 4px; break-inside: avoid; font-size: 9.2pt; }
.encadre-titre { font-weight: bold; margin-bottom: 5px; font-size: 10pt; }
.encadre p:last-child, .encadre ul:last-child, .encadre ol:last-child { margin-bottom: 0; }
.encadre-note { background: #eff6ff; border-color: #93c5fd; }
.encadre-note .encadre-titre { color: #1e40af; }
.encadre-warn { background: #fffbeb; border-color: #fcd34d; }
.encadre-warn .encadre-titre { color: #92400e; }
.encadre-ok { background: #f0fdf4; border-color: #86efac; }
.encadre-ok .encadre-titre { color: #166534; }
.encadre-key { background: #f1f5f9; border-color: #475569; border-left-width: 5px; }
.encadre-key .encadre-titre { color: #0f2d52; }
.cover {
  height: 263mm; border: 3px solid #1e3a5f; padding: 18px 24px; margin: 0;
  background: linear-gradient(180deg, #f8fafc 0%, #ffffff 100%);
  display: flex; flex-direction: column; justify-content: center;
  break-after: page; page-break-after: always; overflow: hidden;
}
.cover h1 { font-size: 28pt; text-align: center; border: none; color: #0f2d52; margin: 12px 0 8px 0; }
.cover h3 { text-align: center; font-size: 13pt; color: #334155; font-weight: normal; margin: 6px 0; }
.cover table { font-size: 9.3pt; margin: 18px 0 12px 0; }
.cover td { padding: 5px 7px; }
.cover td:first-child { font-weight: bold; width: 33%; background: #f1f5f9; }
.toc { border: 1px solid #cbd5e1; background: #f8fafc; padding: 8px 14px; margin: 4px 0 10px 0; break-after: page; page-break-after: always; }
.toc h2 { margin-top: 0; font-size: 12pt; }
.toc ul.toc-root { list-style: none; margin: 0; padding-left: 0; }
.toc li { margin: 1.2px 0; font-size: 8.8pt; font-weight: normal; }
.toc ul.toc-sub { list-style: none; padding-left: 16px; margin: 1px 0; }
.toc ul.toc-sub li { font-size: 8.2pt; color: #334155; margin: 0.8px 0; }
.toc a { color: #0f2d52; }
"""


def build_toc(converted: str) -> str:
    after_toc = converted.split("@@TOC_PLACEHOLDER@@", 1)[-1]
    headings = re.findall(
        r'<h([123]) id="(sec-\d+)"[^>]*>(.*?)</h\1>', after_toc, flags=re.S
    )
    parts = ['<nav class="toc"><h2>Sommaire du rapport</h2>', '<ul class="toc-root">']
    sub_open = False
    first = True
    for lvl, hid, title in headings:
        if int(lvl) in (1, 2):
            if sub_open:
                parts.append("</ul></li>")
                sub_open = False
            elif not first:
                parts.append("</li>")
            parts.append(f'<li><a href="#{hid}">{title}</a>')
            first = False
        else:
            if not sub_open:
                parts.append('<ul class="toc-sub">')
                sub_open = True
            parts.append(f'<li><a href="#{hid}">{title}</a></li>')
    if sub_open:
        parts.append("</ul>")
    if not first:
        parts.append("</li>")
    parts.append("</ul></nav>")
    return "".join(parts)


def main():
    md_text = SRC_MD.read_text(encoding="utf-8")
    lines = md_text.splitlines()
    embed_counter = [0]
    body = convert_lines(lines, embed_counter)
    toc_html = build_toc(body)
    body = body.replace("@@TOC_PLACEHOLDER@@", toc_html)

    doc = f"""<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>SmartParking Connect — Rapport de projet (ENSAM Master BDIoT)</title>
<style>
{CSS}
</style>
</head>
<body>
{body}
</body>
</html>
"""
    OUT_HTML.write_text(doc, encoding="utf-8")
    print(f"[OK] Rapport HTML genere : {OUT_HTML}")
    print(f"     Images integrees en base64 : {embed_counter[0]}")
    print(f"     Taille du fichier HTML     : {OUT_HTML.stat().st_size} octets")


if __name__ == "__main__":
    main()
