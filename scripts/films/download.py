#!/usr/bin/env python3
"""Downloads the raw film data from Wikidata (CC0).

The list of films comes from QLever, a fast copy of Wikidata. Genres and people come from Wikidata's own
service in small slices, one after the other.

Usage: python3 scripts/films/download.py OUTPUT_FOLDER
Files that already exist are kept, so an interrupted download can be continued.
"""
import os, re, sys, time, urllib.error, urllib.parse, urllib.request

URL = "https://qlever.dev/api/wikidata"
PREFIX = """PREFIX wd: <http://www.wikidata.org/entity/>
PREFIX wdt: <http://www.wikidata.org/prop/direct/>
PREFIX wikibase: <http://wikiba.se/ontology#>
PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>
"""
# Three or more Wikipedia links, or made in East Africa.
FILMS = """{ SELECT DISTINCT ?f WHERE { ?f wdt:P31 wd:Q11424 .
  { ?f wikibase:sitelinks ?n . FILTER(?n >= 3) } UNION { VALUES ?c { wd:Q924 wd:Q114 wd:Q1036 } ?f wdt:P495 ?c } } }"""

QUERIES = {
    "films": f"SELECT ?f (MAX(?s) AS ?links) (MIN(?d) AS ?date) (MIN(?t) AS ?tmdb) (MIN(?m) AS ?minutes) WHERE {{ {FILMS} ?f wikibase:sitelinks ?s . OPTIONAL {{ ?f wdt:P577 ?d }} OPTIONAL {{ ?f wdt:P4947 ?t }} OPTIONAL {{ ?f wdt:P2047 ?m }} }} GROUP BY ?f",
    "labels": f"SELECT ?f ?l WHERE {{ {FILMS} ?f rdfs:label ?l . FILTER(LANG(?l) = \"en\") }}",
    "mul": f"SELECT ?f ?l WHERE {{ {FILMS} ?f rdfs:label ?l . FILTER(LANG(?l) = \"mul\") }}",
    "original": f"SELECT ?f (MIN(?l) AS ?o) WHERE {{ {FILMS} ?f wdt:P1476 ?l }} GROUP BY ?f",
}

def fetch(name, folder):
    path = os.path.join(folder, name + ".tsv")
    if os.path.exists(path):
        return print(name, "already there", flush=True)
    data = urllib.parse.urlencode({"query": PREFIX + QUERIES[name]}).encode()
    for attempt in range(40):
        request = urllib.request.Request(URL, data, {"Accept": "text/tab-separated-values", "User-Agent": "film-list-builder/1.0"})
        try:
            with urllib.request.urlopen(request, timeout=300) as answer, open(path + ".part", "wb") as out:
                while block := answer.read(1 << 20):
                    out.write(block)
            os.rename(path + ".part", path)
            return print(name, os.path.getsize(path), "bytes", flush=True)
        except urllib.error.HTTPError as error:
            text = error.read().decode(errors="replace")[:600]
            wait = re.search(r"retry in (\d+)s", text)
            seconds = int(wait.group(1)) + 5 if wait else 60
            print(name, error.code, "" if wait else text, "waiting", seconds, flush=True)
            if error.code == 400:
                raise SystemExit("The query is wrong: " + name)
        except OSError as error:
            seconds = 60
            print(name, error, flush=True)
        time.sleep(seconds)
    raise SystemExit("Gave up on " + name)

def ask(query):
    """One question to Wikidata's own service. It asks busy clients to wait, and we do."""
    data = urllib.parse.urlencode({"query": query}).encode()
    for attempt in range(8):
        request = urllib.request.Request("https://query.wikidata.org/sparql", data, {"Accept": "text/tab-separated-values", "User-Agent": "film-list-builder/1.0"})
        try:
            with urllib.request.urlopen(request, timeout=70) as answer:
                return answer.read().decode().splitlines()[1:]
        except urllib.error.HTTPError as error:
            time.sleep(int(error.headers.get("Retry-After") or 20 * (attempt + 1)))
        except OSError:
            time.sleep(10)
    raise SystemExit("Wikidata does not answer")

def sliced(folder, name, ids, query, size=2000):
    path = os.path.join(folder, name + ".tsv")
    if os.path.exists(path):
        return print(name, "already there", flush=True)
    ids = sorted(ids)
    with open(path + ".part", "w") as out:
        out.write("header\n")
        for start in range(0, len(ids), size):
            lines = ask(query % " ".join("wd:" + i for i in ids[start:start + size]))
            out.write("".join(line + "\n" for line in lines))
    os.rename(path + ".part", path)
    print(name, os.path.getsize(path), "bytes", flush=True)

def column(folder, name, _):
    with open(os.path.join(folder, name + ".tsv")) as file:
        next(file)
        for line in file:
            yield [cell.rsplit("/", 1)[-1].rstrip(">\n") for cell in line.rstrip("\n").split("\t")]

def rest(folder):
    films = {row[0] for row in column(folder, "films", 0)}
    sliced(folder, "genreids", films, "SELECT ?f ?g WHERE { VALUES ?f { %s } ?f wdt:P136 ?g }")
    sliced(folder, "directors", films, "SELECT ?f ?p WHERE { VALUES ?f { %s } ?f wdt:P57 ?p }")
    sliced(folder, "cast", films, "SELECT ?f ?p ?s WHERE { VALUES ?f { %s } ?f wdt:P161 ?p . ?p wikibase:sitelinks ?s }")
    names = 'SELECT ?p ?l WHERE { VALUES ?p { %s } ?p rdfs:label ?l . FILTER(LANG(?l) = "XX") }'
    sliced(folder, "genrenames", {row[1] for row in column(folder, "genreids", 1)}, names.replace("XX", "en"))
    # Names are needed only for directors and the six best-known actors of each film.
    cast = {}
    for film, person, links in column(folder, "cast", 1):
        cast.setdefault(film, set()).add((-int(re.match(r'"?(\d+)', links).group(1)), person))
    people = {row[1] for row in column(folder, "directors", 1)} | {p for group in cast.values() for _, p in sorted(group)[:6]}
    people = {p for p in people if re.fullmatch(r"Q\d+", p)}
    print(len(people), "people", flush=True)
    sliced(folder, "people", people, names.replace("XX", "en"))
    sliced(folder, "peoplemul", people, names.replace("XX", "mul"))

if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    for query in QUERIES:
        fetch(query, sys.argv[1])
    rest(sys.argv[1])
    print("DONE", flush=True)
