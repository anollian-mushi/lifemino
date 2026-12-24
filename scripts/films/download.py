#!/usr/bin/env python3
"""Downloads the raw film data from Wikidata (CC0) through QLever.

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
    "genres": f"SELECT ?f ?l WHERE {{ {FILMS} ?f wdt:P136 ?g . ?g rdfs:label ?l . FILTER(LANG(?l) = \"en\") }}",
    "directors": f"SELECT ?f ?p WHERE {{ {FILMS} ?f wdt:P57 ?p }}",
    "cast": f"SELECT ?f ?p ?s WHERE {{ {FILMS} ?f wdt:P161 ?p . ?p wikibase:sitelinks ?s }}",
    "people": f"SELECT DISTINCT ?p ?l WHERE {{ {{ SELECT DISTINCT ?p WHERE {{ {FILMS} ?f wdt:P57|wdt:P161 ?p }} }} ?p rdfs:label ?l . FILTER(LANG(?l) = \"en\") }}",
    "peoplemul": f"SELECT DISTINCT ?p ?l WHERE {{ {{ SELECT DISTINCT ?p WHERE {{ {FILMS} ?f wdt:P57|wdt:P161 ?p }} }} ?p rdfs:label ?l . FILTER(LANG(?l) = \"mul\") }}",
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

if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    for query in QUERIES:
        fetch(query, sys.argv[1])
    print("DONE", flush=True)
