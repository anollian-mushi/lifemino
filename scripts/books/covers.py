#!/usr/bin/env python3
"""Makes the pictures on the covers of the free books.

Usage: covers.py <folder for the downloads> <app/src/main/assets/books/covers>

covers.tsv holds the book, the middle and size of the square to cut out, the title, the artist, the museum, its number and
the address. Every work is in the public domain and its photograph was released by the museum under CC0.
"""
import io, json, subprocess, sys, time
from pathlib import Path
from PIL import Image

store, target = map(Path, sys.argv[1:3]); store.mkdir(parents=True, exist_ok=True); target.mkdir(parents=True, exist_ok=True)
credits = {}
for line in (Path(__file__).parent / "covers.tsv").read_text().splitlines():
    book, x, y, size, title, artist, museum, number, address = line.split("\t")
    file = store / f"{museum[:7].strip().replace(' ', '')}-{number}.jpg"
    if not file.exists() or file.stat().st_size < 5000: subprocess.run(["curl", "-sL", "-m", "40", "-o", file, address], check=True); time.sleep(.6)
    picture = Image.open(file).convert("RGB"); w, h = picture.size; side = min(w, h) * float(size)
    left = min(max(w * float(x) - side / 2, 0), w - side); top = min(max(h * float(y) - side / 2, 0), h - side)
    picture.crop(tuple(map(round, (left, top, left + side, top + side)))).resize((480, 480), Image.LANCZOS).save(target / f"{book}.webp", quality=76, method=6)
    credits[book] = f"{title}, {artist}, {museum}" if artist else f"{title}, {museum}"
(target / "credits.json").write_text(json.dumps(credits, ensure_ascii=False, indent=1) + "\n")
