# Lifemino

A private life app for Android by AnoDomino: tasks, planner, goals, diary, money, learning, books, cinema and a
place for prayer and reflection. Everything stays on the phone. No account, no ads, no tracking.

## Build it on your computer

macOS or Linux:

    ./setup.sh

Windows: double-click `setup.bat`, or type

    setup.bat

It finds Java and the Android SDK, asks what to build (APK, AAB or both) and for the password of the
signing key. The finished files are put into the folder `output`. A build changes no file in the project.

**The signing key** is not in this repository. It belongs in the folder `Lifemino-key` in your home
folder. Every version must be signed with this same key, or it cannot be installed over the old one.
The script never makes a new key; it stops and says so.

**A new version:** raise `versionName` and `versionCode` in `version.properties`.

## For developers

- [docs/PLAN.md](docs/PLAN.md): decisions, architecture, data, backups, tests, Google Play
- [docs/PRIVACY.md](docs/PRIVACY.md): privacy policy
- `./gradlew :core:test :app:testDebugUnitTest` runs the tests that need no phone
- `.github/workflows/device.yml` uses the release build on an emulated Pixel 7, see `tests/device/run.py`
- `scripts/films` makes the film list from Wikidata, `scripts/quotes` the quotations, `scripts/questions` the first questions, `scripts/books` the free books

© 2026 AnoDomino. All rights reserved. Film facts: Wikidata (CC0). Fonts: Bricolage Grotesque, Fraunces and Literata (OFL 1.1).
Books: public domain, texts by Project Gutenberg's volunteers. Quotations: Wikiquote. Questions: Open Trivia Database (CC BY-SA 4.0). Quran in Arabic: Tanzil (CC BY 3.0).
