"""Downloads the starter questions from the Open Trivia Database (opentdb.com, CC BY-SA 4.0).

usage: python3 download.py folder
The site allows one request in five seconds, so this takes a few minutes.
"""
import html, json, os, re, sys, time, urllib.request

WANTED = {"science": [17, 19], "tech": [18, 30], "film": [11, 14], "books": [10], "history": [23, 24], "arts": [25, 12], "sport": [21], "geography": [22], "myths": [20], "general": [9], "nature": [27]}
UNFIT = re.compile(r"\b(sex\w*|porn\w*|nazi\w*|hitler|holocaust|rape\w*|suicid\w*|genital\w*|penis|vagina|cocaine|heroin|marijuana|cannabis|drug|murder\w*|serial killer|erotic|nude|naked|fuck\w*|shit|bitch|hentai|orgasm|slur|genocide|playboy|stripper|prostitut\w*|terroris\w*|massacre|execut\w*|beheaded|torture\w*)\b", re.I)

def ask(url):
    for attempt in range(6):
        time.sleep(5.3)
        try:
            with urllib.request.urlopen(url, timeout=30) as r: d = json.load(r)
            if d.get("response_code", 0) != 5: return d
        except Exception as e: print("again:", type(e).__name__, flush=True); time.sleep(8)
    return {"response_code": 9, "results": []}

folder = sys.argv[1]; os.makedirs(folder, exist_ok=True)
token = json.load(urllib.request.urlopen("https://opentdb.com/api_token.php?command=request"))["token"]
for name, categories in WANTED.items():
    found = {}
    for category in categories:
        for level in ("easy", "medium"):
            for amount in (50, 50, 25, 10):
                d = ask(f"https://opentdb.com/api.php?amount={amount}&category={category}&difficulty={level}&type=multiple&token={token}")
                if d["response_code"] == 4: continue
                for q in d["results"]:
                    t = html.unescape(q["question"]).strip(); a = html.unescape(q["correct_answer"]).strip(); w = [html.unescape(x).strip() for x in q["incorrect_answers"]]
                    if not UNFIT.search(" ".join([t, a, *w])) and len(t) < 220 and len({a, *w}) == 4: found[t] = [t, a, *w]
    with open(f"{folder}/{name}.json", "w") as f: json.dump(list(found.values()), f, ensure_ascii=False, separators=(",", ":"))
    print(name, len(found), flush=True)
