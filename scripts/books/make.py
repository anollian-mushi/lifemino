#!/usr/bin/env python3
"""Turns the chosen books from Project Gutenberg into small text files for the app.

Usage: make.py <folder with <number>.html> <app/src/main/assets/books>

list.tsv holds number, shelf, title, author and translator. Everyone named there died at least seventy years ago, and
the parts by others (Project Gutenberg's own header and licence, transcribers' notes, a later appendix) are taken out.
One line of a file is one paragraph. "# " starts a chapter, "## " a smaller heading. \\x02 and \\x03 enclose italics.
"""
import json, re, sys, unicodedata
from pathlib import Path
from bs4 import BeautifulSoup, NavigableString, Tag

source, target = map(Path, sys.argv[1:3]); here = Path(__file__).parent
BLOCK = {"p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "li", "ul", "ol", "table", "tr", "section", "body", "center", "dl", "dt", "dd", "hr"}
# Where a book really begins and ends, if its first or last pages are lists, advertisements or by someone else.
# number: (first heading, which of its matches, last heading or None, headings that start a chapter)
CUT = {
    15877: (r"^I\.$", 0, r"^INDEXES", "h2"), 45109: (r"^THE ENCHIRIDION$", -1, r"^FOOTNOTES", "h3"), 10661: (r"^A SELECTION FROM THE DISC", -1, None, "h2 h3"),
    64576: (r"^THE FIRST BOOK OF THE DIALOGUES", 0, r"^INDEX", "h2"), 1656: (r"^INTRODUCTION", 0, None, "h2"), 1657: (r"^INTRODUCTION", 0, None, "h2"), 1658: (r"^INTRODUCTION", 0, None, "h2"), 1600: (r"^INTRODUCTION", 0, None, "h2"),
    1497: (r"^INTRODUCTION AND", 0, None, "h2"), 8438: (r"^BOOK I$", 0, None, "h2"), 2808: (r"^ON FRIENDSHIP", 0, None, "h2"), 14328: (r"^BOOK I\. ", 0, r"^REFERENCES", "h2"), 216: (r"^PART 1", 0, None, "h2"),
    3330: (r"^CONFUCIAN ANALECTS\. BOOK I\.", 0, None, "h2 h4 h5"), 59: (r"^PREFATORY", 0, None, "h2"), 34901: (r"^CHAPTER I\.", 0, None, "h2"), 1998: (r"PROLOGUE\.$", 0, r"^APPENDIX", "h2"), 4363: (r"^PREFACE", 0, r"^FROM THE HEIGHTS", "h2"),
    10741: (r"^INTRODUCTION", 0, None, "h2"), 205: (r"^ECONOMY", 0, None, "h2"), 2944: (r"^I\. HISTORY", 0, None, "h2"), 5116: (r"^PREFACE", 0, None, "h2"), 58585: (r"^THE PROPHET$", -1, None, "h2"), 6842: (r"^I$", 0, None, "h3 h4 h2"),
    935: (r"^PREFACE", 0, r"^FOOTNOTES", "h2"), 4507: (r"^FOREWORD", 0, None, "h2 h3"), 10740: (r"^THE POWER OF MED", -1, None, "h2"), 20203: (r"^I$|^I\b.*ANCESTRY|^ANCESTRY", 0, r"^BIBLIOGRAPHY", "h3 h4"), 2274: (r"^PREFACE", 0, None, "h2 h3"),
    59844: (r"^PREFACE", 0, r"^TRANSCRIBER", "h2"), 13160: (None, 0, None, "h2"), 21622: (r"^PREFACE", 0, None, "h2 h3"), 8581: (r"^By P", 0, None, "h2"), 368: (r"^ACRES OF DIAMONDS$", -1, r"^HIS LIFE AND", "h2"), 27203: (None, 0, None, "h2"), 2376: (r"^CHAPTER I\.", 0, None, "h2"),
}
# From this paragraph on there are only advertisements or notes of the publisher.
TAIL = {13160: r"^Inspirational Books|Press Reviews|DR\. MARDEN.S|BOOKS BY", 1657: r"^Cp\.$|^Apology$", 2944: r"^Next Volume", 1497: r"^New original cover", 59844: r"ELIZABETH TOWNE|^FURTHER AIDS|^THE END|Nautilus", 14328: r"Elliot Stock"}
JUNK = re.compile(r"transcriber|project gutenberg|e-?text prepared|produced by|distributed proofread|gutenberg\.org|\[illustration|^\[?pg \d+\]?$|^contents\.?$|^table of contents|^the end\.?$|^finis\.?$|^\*[\s*]*$", re.I)

def clean(text): return re.sub(r"\s+", " ", re.sub(r"\s*\[Transcriber[^\]]*\]", "", unicodedata.normalize("NFC", text.replace("\xa0", " ").replace("\xad", "")))).strip()

def words(node):
    out = []
    def walk(n):
        for c in n.children:
            if isinstance(c, NavigableString):
                if type(c) is NavigableString: out.append(str(c).replace("\n", " "))
            elif isinstance(c, Tag):
                if c.name == "br": out.append("\n" if verse else " ")
                elif c.name in ("i", "em"): out.append("\x02"); walk(c); out.append("\x03")
                else: walk(c)
    verse = len(node.find_all("br")) >= 2
    walk(node); text = "".join(out)
    text = re.sub(r"\x02(\s*)\x03", r"\1", text)
    lines = [clean(l) for l in text.split("\n")]
    # Lines of a poem stay lines.
    return "\x0b".join(l for l in lines if l)

def blocks(root):
    for node in root.children:
        if isinstance(node, NavigableString):
            if type(node) is NavigableString and clean(str(node)): yield "p", clean(str(node))
        elif not isinstance(node, Tag): continue
        elif node.name in ("h1", "h2", "h3", "h4", "h5", "h6"): yield node.name, clean(re.sub(r"[\x02\x03\x0b]", " ", words(node)))
        elif node.name == "table":
            if not node.find("a", href=re.compile("^#")):
                for row in node.find_all("tr"):
                    t = clean(" ".join(c.get_text(" ") for c in row.find_all(["td", "th"])))
                    if t: yield "p", t
        elif node.name in BLOCK and any(isinstance(c, Tag) and c.name in BLOCK for c in node.children): yield from blocks(node)
        elif node.name in BLOCK or node.name in ("span", "a", "i", "em", "b"):
            t = words(node)
            if t: yield "p", t

def title_case(t):
    if not t.isupper() or len(t) < 5: return t
    t = t.replace("’", "’"); small = {"a", "an", "and", "as", "at", "by", "for", "from", "in", "into", "of", "on", "or", "the", "to", "with", "is"}
    done = [w.lower() if i and w.lower() in small and not t.split()[i - 1].endswith((".", ":", "—")) else w if re.fullmatch(r"[IVXLC]+[.:]?", w) else w[:1] + w[1:].lower() for i, w in enumerate(t.split())]
    return re.sub(r"(\w)’S\b", r"\1’s", " ".join(done))

index = []
for line in (here / "list.tsv").read_text().splitlines():
    number, shelf, title, author, translator = (line.split("\t") + [""] * 5)[:5]; number = int(number)
    soup = BeautifulSoup((source / f"{number}.html").read_bytes(), "lxml")
    for bad in soup.select("#pg-header, #pg-footer, .pg-boilerplate, #pg-machine-header, script, style, .pagenum, .pageno, .page, .pgnum, .caption, .figcenter, .figleft, .figright, figure, img, .toc, #toc"):
        if bad.name not in ("body", "html"): bad.decompose()
    for box in soup.find_all(["ul", "ol", "p", "div"]):
        if box.decomposed: continue
        links = box.find_all("a", href=re.compile("^#"))
        # A list of links to chapters is a table of contents. The app makes its own.
        if len(links) >= 4 and sum(len(l.get_text()) for l in links) > .5 * max(1, len(box.get_text().strip())): box.decompose()
    found = [(k, t) for k, t in blocks(soup.body) if t]
    first, which, last, chapters = CUT[number]
    if number in (13160, 27203): found = [("h2" if k == "p" and len(t) < 90 and t.upper() == t and re.search("[A-Z]{3}", t) else k, t) for k, t in found]
    heads = [i for i, (k, t) in enumerate(found) if k[0] == "h"]
    a = [i for i in heads if first and re.search(first, found[i][1], re.I)]
    if first and not a: sys.exit(f"{number}: no start. " + " | ".join(found[i][1][:30] for i in heads[:25]))
    a = a[which] if first else 0; z = next((i for i in heads if last and i > a and re.search(last, found[i][1], re.I)), None)
    if last and z is None: sys.exit(f"{number}: no end")
    found = [(k, t) for k, t in found[a:z] if not JUNK.search(t) or len(t) > 400]
    if number in TAIL:
        half = len(found) // 2; stop = next((i for i, (k, t) in enumerate(found) if i > half and re.search(TAIL[number], t, re.I)), None)
        if stop is None: sys.exit(f"{number}: no tail")
        found = found[:stop]
    if number == 8581: found[0] = ("h2", "Money getting")
    lines = []
    for kind, text in found:
        # Notes added by an editor of a later edition.
        if number in (20203, 45109):
            if re.match(r"\[\d+\]", text): continue
            text = re.sub(r"\[\d+\]", "", text)
        if number == 21622 and kind[0] == "h" and not re.match("chapter|preface|list", text, re.I) and not (lines and re.fullmatch(r"# chapter [ivxl]+", lines[-1], re.I)): continue
        if re.fullmatch(r"FOOTNOTES?:?|\[?ILLUSTRATIONS?\]?", text, re.I): continue
        if kind[0] == "h":
            mark = "# " if kind in chapters.split() else "## "; text = title_case(text).strip(" .") or text
            if number == 13160 and not re.match("chapter", text, re.I): mark = "## "
            if number == 15877 and mark == "# ": text = "Book " + text
            # "Chapter I" with its name in the next heading becomes one line. A heading that is repeated is kept once.
            if lines and lines[-1].startswith("# ") and re.fullmatch(r"# (chapter|book|part|section|essay|lecture)?\s*[ivxlc\d]+\.?", lines[-1], re.I) and kind in chapters: lines[-1] = lines[-1].rstrip(".") + ". " + text
            elif mark == "# " and re.sub(r"\W", "", next((l for l in reversed(lines) if l.startswith("# ")), "")).lower().endswith(re.sub(r"\W", "", text).lower()): continue
            else: lines.append(mark + text)
        else: lines.append(text.lstrip("# "))
    if number == 21622 and "# List of Portraits" in lines:
        a = lines.index("# List of Portraits"); z = next(i for i in range(a + 1, len(lines)) if lines[i].startswith("# ")); del lines[a:z]
    # Headings with nothing under them at the very start belong to the title page.
    lines = [l for i, l in enumerate(lines) if not (l.startswith("#") and (i + 1 == len(lines) or lines[i + 1].startswith("# ")))]
    if not lines[0].startswith("# "): lines.insert(0, "# " + title)
    slug = re.sub(r"[^a-z0-9]+", "-", unicodedata.normalize("NFD", title).encode("ascii", "ignore").decode().lower()).strip("-")
    if any(b["id"] == slug for b in index): sys.exit(f"twice: {slug}")
    count = sum(len(l.split()) for l in lines); target.mkdir(parents=True, exist_ok=True)
    (target / f"{slug}.txt").write_text("\n".join(lines) + "\n")
    index.append(dict(id=slug, shelf=shelf, title=title, author=re.sub(r" \([^)]*\)", "", author), translator=re.sub(r" \([^)]*\)", "", translator), words=count, gutenberg=number))
(target / "index.json").write_text(json.dumps(index, ensure_ascii=False, indent=1) + "\n")
