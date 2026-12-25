"""Reads a Wikiquote dump and writes every sourced quotation of a person as one JSON line.

usage: python3 extract.py enwikiquote-latest-pages-articles.xml.bz2 people.jsonl
"""
import bz2, html, json, re, sys
from multiprocessing import Pool

BAD_SECTION = re.compile(r"about|disput|misattrib|mis-attrib|attribut|unsourc|unverif|doubt|spurious|apocryph|external|see also|criticism|note|reference|bibliograph|further|link|quoted by|cast|tagline|dialogue|fiction|parod|hoax|fake|lyrics|epitaph|last words|in popular|said of|praise|others on|tribute|footnote|source|controvers", re.I)
CATEGORY = re.compile(r"\[\[Category:([^\]|]+)", re.I)

def plain(s):
    s = html.unescape(s)
    s = re.sub(r"<!--.*?-->", "", s, flags=re.S)
    s = re.sub(r"<ref[^>/]*/>|<ref.*?</ref>", "", s, flags=re.S | re.I)
    s = re.sub(r"<br\s*/?>", " ", s, flags=re.I)
    s = re.sub(r"\[\[(?:File|Image):[^\]]*\]\]", "", s, flags=re.I)
    s = re.sub(r"\[\[(?:[^\]|]*\|)?([^\]]*)\]\]", r"\1", s)
    s = re.sub(r"\[(?:https?:)?//\S+\s*([^\]]*)\]", r"\1", s)
    s = re.sub(r"\{\{\s*w\s*\|(?:[^{}|]*\|)?([^{}|]*)\}\}", r"\1", s, flags=re.I)
    s = re.sub(r"\{\{\s*(?:lang|smallcaps|sc|nowrap|nobr)\s*\|(?:[^{}|]*\|)?([^{}|]*)\}\}", r"\1", s, flags=re.I)
    for _ in range(3): s = re.sub(r"\{\{[^{}]*\}\}", "", s)
    s = re.sub(r"</?[a-zA-Z][^>]*>", "", s)
    s = re.sub(r"'''''|'''|''", "", s)
    return re.sub(r"\s+", " ", s).strip()

def page(raw):
    if "<ns>0</ns>" not in raw or "<redirect" in raw: return None
    title = html.unescape(re.search(r"<title>(.*?)</title>", raw).group(1))
    m = re.search(r"<text[^>]*>(.*?)</text>", raw, re.S)
    if not m: return None
    text = html.unescape(m.group(1)); cats = [c.strip() for c in CATEGORY.findall(text)]
    if not cats: return None
    quotes, bad, heads, current = [], [], {}, None
    for line in text.split("\n"):
        h = re.match(r"^(={2,6})\s*(.*?)\s*\1\s*$", line)
        if h:
            level = len(h.group(1)); heads = {k: v for k, v in heads.items() if k < level}; heads[level] = plain(h.group(2)); current = None; continue
        if any(BAD_SECTION.search(v) for v in heads.values()): continue
        b = re.match(r"^(\*+)\s*(.*)$", line)
        if not b: 
            if line.strip(): current = None
            continue
        if len(b.group(1)) == 1:
            t = plain(b.group(2))
            current = [t, "", " / ".join(v for v in heads.values() if v.lower() not in ("quotes", "sourced", "quotations")), "'''" in b.group(2)]; quotes.append(current)
        elif current is not None and len(b.group(1)) == 2:
            current[1] = (current[1] + " | " + plain(b.group(2))).strip(" |")[:400]
    intro = plain(re.split(r"\n==|\n\*", re.sub(r"\{\{[^{}]*\}\}|\[\[(?:File|Image):.*?\]\]\n", "", text))[0])[:300]
    return dict(title=title, intro=intro, cats=cats, quotes=quotes) if quotes else None

def pages(path):
    buffer = ""
    with bz2.open(path, "rt", encoding="utf-8") as f:
        while True:
            part = f.read(1 << 22)
            if not part: return
            buffer += part
            *whole, buffer = buffer.split("</page>")
            yield from whole

if __name__ == "__main__":
    n = q = 0
    with Pool() as pool, open(sys.argv[2], "w") as out:
        for p in pool.imap(page, pages(sys.argv[1]), chunksize=64):
            if p: out.write(json.dumps(p, ensure_ascii=False) + "\n"); n += 1; q += len(p["quotes"])
    print(n, "pages,", q, "quotations")
