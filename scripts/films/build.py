#!/usr/bin/env python3
"""Makes the film list for the app from the files of download.py.

Usage: python3 scripts/films/build.py INPUT_FOLDER app/src/main/assets/films-1.db
"""
import csv, os, re, sqlite3, sys, unicodedata
from collections import defaultdict

csv.field_size_limit(1 << 24)
folder, target = sys.argv[1:3]

def rows(name):
    path = os.path.join(folder, name + ".tsv")
    if not os.path.exists(path):
        print("missing:", name); return
    with open(path, encoding="utf-8") as file:
        next(file)
        for line in file:
            yield [clean(cell) for cell in line.rstrip("\n").split("\t")]

def clean(cell):
    if cell.startswith("<http"): return cell.rsplit("/", 1)[1].rstrip(">")
    match = re.match(r'^"(.*)"(@[\w-]+|\^\^<.*>)?$', cell, re.S)
    text = match.group(1) if match else cell
    return re.sub(r"\\(.)", lambda m: {"n": " ", "t": " ", "r": " "}.get(m.group(1), m.group(1)), text).strip()

def fold(text):
    """The same as TextSearch.fold in the app."""
    return "".join(c for c in unicodedata.normalize("NFD", text) if unicodedata.category(c) != "Mn").lower()

def words(text): return " ".join(re.findall(r"[^\W_]+", fold(text)))

title = {}
for name in ("original", "mul", "labels"):       # the English name wins, then the general one
    for film, text in rows(name):
        if text and not re.fullmatch(r"Q\d+", text): title[film] = text
original = {film: text for film, text in rows("original")}

people = {}
for name in ("peoplemul", "people"):
    for person, text in rows(name):
        if text and "|" not in text: people[person] = text

def genre(text):
    text = re.sub(r"\b(films?|movies?|cinema|genre)\b", "", text.lower()).strip(" -")
    text = re.sub(r"\s+", " ", text)
    return {"science fiction": "science fiction", "romance": "romance", "romantic": "romance", "comedic": "comedy", "drama television series": "drama", "biographical": "biography",
            "animated": "animation", "documentary": "documentary", "musical": "music", "children's": "children", "family": "family", "crime": "crime"}.get(text, text)

genres = defaultdict(list)
names = {item: text for item, text in rows("genrenames")}
for film, item in rows("genreids"):
    name = genre(names.get(item, ""))
    if name and "|" not in name and len(name) < 30 and name not in genres[film]: genres[film].append(name)
count = defaultdict(int)
for names in genres.values():
    for name in names: count[name] += 1

directors = defaultdict(list)
for film, person in rows("directors"):
    if person in people and people[person] not in directors[film]: directors[film].append(people[person])
cast = defaultdict(list)
for film, person, links in rows("cast"):
    if person in people: cast[film].append((int(links), people[person]))

if os.path.exists(target): os.remove(target)
db = sqlite3.connect(target)
db.executescript("""PRAGMA page_size = 4096;
CREATE TABLE film (id INTEGER PRIMARY KEY, title TEXT NOT NULL, original TEXT, year INTEGER, minutes INTEGER, genres TEXT, directors TEXT, actors TEXT, tmdb INTEGER, fame INTEGER NOT NULL);
CREATE TABLE genre (name TEXT PRIMARY KEY, films INTEGER NOT NULL);
CREATE VIRTUAL TABLE film_text USING fts4(content="", title, people);""")
stats = defaultdict(int)
for film, links, date, tmdb, minutes in rows("films"):
    # The app is for everybody.
    if any("porn" in g for g in genres[film]): stats["left out"] += 1; continue
    if film not in title: stats["without a title"] += 1; continue
    year = int(date[:4]) if re.match(r"\d{4}-", date) else None
    if year is not None and not 1870 <= year <= 2100: year = None
    # Wikidata has a few lengths in seconds or hours.
    length = round(float(minutes)) if re.fullmatch(r"[\d.]+", minutes) else None
    if length is not None and not 1 <= length <= 900: length = None
    number = int(film[1:])
    kinds = sorted(genres[film], key=lambda g: -count[g])[:4]
    who = directors[film][:3]
    actors = [name for _, name in sorted(set(cast[film]), key=lambda c: (-c[0], c[1]))][:6]
    first = original.get(film) if original.get(film) != title[film] else None
    db.execute("INSERT INTO film VALUES (?,?,?,?,?,?,?,?,?,?)", (number, title[film], first, year, length, "|".join(kinds) or None, "|".join(who) or None, "|".join(actors) or None,
               int(tmdb) if tmdb.isdigit() else None, int(links)))
    db.execute("INSERT INTO film_text (docid, title, people) VALUES (?,?,?)", (number, words(title[film] + " " + (first or "")), words(" ".join(who + actors))))
    for name, value in (("films", 1), ("year", year), ("minutes", length), ("genres", kinds), ("director", who), ("cast", actors), ("tmdb", tmdb)): stats[name] += bool(value)
db.executemany("INSERT INTO genre VALUES (?,?)", [(n, c) for n, c in count.items() if c >= 30 and n not in ("erotic", "sexploitation")])
db.execute("INSERT INTO film_text(film_text) VALUES('optimize')")
db.execute("CREATE INDEX film_tmdb ON film(tmdb)"); db.execute("CREATE INDEX film_fame ON film(fame)")
db.commit(); db.execute("VACUUM"); db.close()
print(dict(stats), os.path.getsize(target) // 1024, "KB")
