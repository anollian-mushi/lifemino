# How the quotations were made

The finished collections are in `app/src/main/assets/quotes`, one line for each: text, author, source and, for the Quran, the Arabic text.

1. `extract.py` reads a Wikiquote dump and leaves out what Wikiquote calls disputed, misattributed or "about" a person.
2. `select.py` sorts people into topics and keeps short, complete sentences that have a source.
3. `rank.py` puts them in order. It was trained with 1,166 quotations that were marked by hand as good or not. Of the best tenth, about 85 in 100 were good.
4. `write.py` writes the files. Bible and Quran verses were chosen by chapter and verse (`verses.py`, `quran-verses.txt`), and their words were copied from the sources below.

The steps after `select.py` also need working files that are not kept here. Never add a quotation from memory.

| Collection | Source |
|---|---|
| People | [Wikiquote](https://en.wikiquote.org), dump of 1 December 2026. Its own texts are CC BY-SA 4.0. The words belong to those who said them |
| Bible | Douay-Rheims, Project Gutenberg 1581, public domain |
| Quran, English | Marmaduke Pickthall, 1930, Project Gutenberg 16955 |
| Quran, Arabic | [Tanzil](https://tanzil.net) Quran Text (Simple, 1.1), CC BY 3.0. It must not be changed |
