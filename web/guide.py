#!/usr/bin/env python3
"""Turns docs/MAKE_A_THEME.md into the page that the app opens for "How to write a theme".

    python3 web/guide.py <guide.md> <page.html>

Knows only the Markdown that the guide uses, and stops at anything else rather than publish it garbled. It also stops at a
link: the edition of the app on Google Play opens this page, and must not lead to a download from anywhere else.
"""
import html
import re
import sys
from pathlib import Path

HEAD = """<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Traveling Trivia: {title}</title>
  <style>
    body {{ margin: 0; background: #050A14; color: #E6EEF8; font: 17px/1.55 system-ui, sans-serif; }}
    main {{ max-width: 44rem; margin: 0 auto; padding: 2rem 1.25rem 4rem; }}
    h1 {{ font-size: 1.7rem; margin: 0 0 .25rem; }}
    h2 {{ font-size: 1.15rem; margin: 2rem 0 .5rem; color: #35E0FF; }}
    p, li {{ margin: .5rem 0; }}
    pre, .wide {{ overflow-x: auto; }}
    pre {{ background: #0C1626; border: 1px solid #1B2C44; border-radius: .5rem; padding: .9rem 1rem; font-size: .85rem; white-space: pre-wrap; }}
    code {{ color: #B9F3FF; }}
    table {{ border-collapse: collapse; width: 100%; margin: .75rem 0; }}
    th, td {{ text-align: left; vertical-align: top; padding: .5rem .6rem; border-bottom: 1px solid #1B2C44; }}
    th {{ color: #9FB2C8; font-weight: 600; }}
  </style>
</head>
<body>
<main>
"""
FOOT = "</main>\n</body>\n</html>\n"


def stop(line, why):
    sys.exit(f"guide.py: {why}: {line!r}")


def inline(text):
    """Code and bold."""
    parts = re.split(r"(`[^`]+`)", text)
    out = []
    for part in parts:
        if len(part) > 2 and part[0] == part[-1] == "`":
            out.append(f"<code>{html.escape(part[1:-1])}</code>")
            continue
        if re.search(r"\]\(|\]\[|!\[|<[a-zA-Z/]|\w://|`", part):
            stop(part, "links, images and HTML are not for this page")
        part = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", html.escape(part))
        if "*" in part:
            stop(part, "unknown emphasis")
        out.append(part)
    return "".join(out)


def cells(row):
    return [c.strip().replace("\\|", "|") for c in re.split(r"(?<!\\)\|", row.strip())[1:-1]]


def convert(text):
    lines = text.splitlines()
    out, title, i = [], None, 0

    def block(more):
        """The lines from here on for which [more] is true."""
        nonlocal i
        start = i
        while i < len(lines) and more(lines[i]):
            i += 1
        return lines[start:i]

    item = re.compile(r"(- |\d+\. )")
    while i < len(lines):
        line = lines[i]
        if not line.strip():
            i += 1
        elif line.startswith("```"):
            if line != "```":
                stop(line, "unknown code block")
            i += 1
            code = block(lambda l: l != "```")
            if i == len(lines):
                stop(line, "a code block without an end")
            i += 1
            out.append("<pre>" + html.escape("\n".join(code)) + "</pre>")
        elif heading := re.fullmatch(r"(##?) (.+)", line):
            level = len(heading[1])
            if (level == 1) != (title is None):
                stop(line, "one title, at the top")
            title = title or heading[2]
            out.append(f"<h{level}>{inline(heading[2])}</h{level}>")
            i += 1
        elif line.startswith("|"):
            rows = [cells(r) for r in block(lambda l: l.startswith("|"))]
            if len(rows) < 3 or any(c.strip("-") for c in rows[1]) or len({len(r) for r in rows}) != 1:
                stop(line, "not a table")
            row = lambda r, tag: "<tr>" + "".join(f"<{tag}>{inline(c)}</{tag}>" for c in r) + "</tr>"
            out += ['<div class="wide"><table>', row(rows[0], "th"), *(row(r, "td") for r in rows[2:]), "</table></div>"]
        elif item.match(line):
            tag = "ul" if line.startswith("-") else "ol"
            items = []
            for l in block(lambda l: item.match(l) or l.startswith("  ")):
                if m := item.match(l):
                    items.append(l[m.end():])
                else:
                    items[-1] += " " + l.strip()
            out += [f"<{tag}>", *(f"<li>{inline(x)}</li>" for x in items), f"</{tag}>"]
        elif re.match(r"[#>+*]|\s|---", line):
            stop(line, "unknown Markdown")
        else:
            out.append("<p>" + inline(" ".join(block(lambda l: l.strip() and not re.match(r"[#|]|```", l) and not item.match(l)))) + "</p>")
    if title is None:
        stop("", "no title")
    return HEAD.format(title=html.escape(title[0].lower() + title[1:])) + "\n".join(out) + "\n" + FOOT


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("usage: guide.py <guide.md> <page.html>")
    Path(sys.argv[2]).write_text(convert(Path(sys.argv[1]).read_text(encoding="utf-8")), encoding="utf-8")
