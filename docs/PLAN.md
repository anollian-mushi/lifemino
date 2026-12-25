# Lifemino: plan

Version 1.1.0 contains everything below. **D** = decided by the owner. **P** = chosen while building.

Lifemino is a private life app for Android: tasks, money, learning, diary, films and reflection in
one place, on the phone, without an account. (D)

## 1. What is in 1.5.0

The owner asked for one complete app instead of small versions (D).

| Section | Contents |
|---|---|
| Today | Prayer times first (D), then tasks, plans, a quote, question of the day, a memory, money, cards |
| Plan | Tasks with reminders, repetition, priority and own categories; day planner; goals with steps |
| Diary | Text, mood, photos, videos, voice notes, place, lock, evening reminder, memories, weekly look back, search |
| Money | Transactions, budgets, savings, investments, lent and borrowed, repeating payments, spreadsheet export |
| Learn | Five questions and a lesson a day from the chosen interests (D), notes, subjects, flashcards, quizzes, nine packs, cards from a text file |
| Cinema | With a TMDB key: films, series and documentaries with posters, and nothing without a poster (D). Always: offline film list from Wikidata, watchlist, stars, reviews, viewings, suggestions, own films, series and pictures, optional TMDB key. Every episode can be rated; a card can be shared (D) |
| Books | 35 free classics of philosophy and self-help, own PDFs; highlights, notes, drawings, bookmarks, search (D) |
| Prayer | On at first (D). Own times, reminders, a number of days, own prayers, gratitude, intentions, thoughts. No built-in prayers, because people of every religion use the app (D) |
| Quotes | 13 topics to choose from, about 8,800 quotations with sources, Bible and Quran (English, Arabic or both) (D) |
| Everywhere | Use with a computer nearby (D), four widgets, reminders, light and dark mode, both backups |

Left out on purpose: AI, accounts, purchases, weather, Anki files, film nights.
**Internet** is used for a few new questions a day (can be switched off) and with the user's own TMDB key.

## 2. Design

- Bottom bar: **Today, Plan, Diary, Money, More**. Prayer, Learn, Cinema and Quotes are under More, with Prayer on top (D). Sections
  can be hidden. Plain names, no "Ano" prefix (D).
- The domino is the sign of the app: dates stand on a tile with a line, and dots show progress.
- Colours: as in a coloured set of dominoes, every part of life has its own colour and number of dots:
  Today yellow, Plan red, Diary teal, Money green, Learn orange, Cinema black, Prayer plum. The ground is
  neutral. The blue of the company belongs to its logo only (D: "one bluish colour everywhere").
- The company logo is used only as cut from the owner's artwork, letters never separated from the
  panel (D). Lifemino has its own icon: two dominoes laid as an L.
- English only for now. The texts are in the Kotlin files and must be moved to resource files before a translation.
- Text scaling, TalkBack labels and 48 dp touch targets are part of "done" for each screen.

### Diary

- One line, one photo or, later, a 30-second voice note is a complete entry (D).
- The question of the day comes from the user's own day, such as a finished task. Written rules, no AI.
- The evening notification is optional, appears only if nothing was added that day, and never shows
  diary text.
- Missed days are not counted, coloured or mentioned (D).
- The lock uses fingerprint, face or the phone's PIN, and hides the diary from screenshots and the
  recent-apps view. While it is locked, no other page or widget shows diary content.
- **What the lock is not:** the diary is not separately encrypted on the phone. Android's own storage
  encryption protects it. A key of our own could be lost, and the diary with it.

## 3. Architecture

| Part | Contents | Rule |
|---|---|---|
| `core` | Rules: repetition, reminders, money, scheduling, backup format | Plain Kotlin, no Android |
| `app`: `data` | Room database, media files, backups, film list, TMDB | Every change goes through `Store`, which checks and saves |
| `app`: `ui`, `work`, `widget` | Compose screens, reminders, widgets | |

- Kotlin, Compose with Material 3, Room 3, Glance and Coil. No analytics or ads libraries.
- Oldest Android: 9 (API 28). Compiled against 37.1, which current Compose requires. Target API 36,
  today's Play minimum; move to 37 before 1.0.
- Ticking a task changes the screen at once. Saving, reminders and widgets follow. If saving fails, the
  tick goes back and the user is told.
- Exact reminders need `SCHEDULE_EXACT_ALARM`, which the user grants; the app explains this once. Without
  it, Android usually delivers within ten minutes, but may take an hour while the phone sleeps.
  `USE_EXACT_ALARM` is reserved by Google for alarm and calendar apps.
- Only the next reminder is given to Android. When it rings, everything due is shown and the next is planned.
- Reminders are planned again after a restart, an update and a change of time zone.
- Photos come through Android's photo picker, which needs no permission. They are copied into the app,
  so that deleting the original does not empty the diary.

### Use with a computer (1.3.0)

The phone hands out a page to a browser nearby (`core/.../Link.kt`, `LinkServer.kt`, `app/.../link`, `assets/desk`).

- There is one set of data, on the phone. The page asks for every view and saves through `Store`, so nothing has
  to be brought together later. If something was changed on the phone meanwhile, the person decides.
- It works over every direct link: Bluetooth tethering, Wi-Fi, hotspot, USB. A browser cannot load a page over
  Bluetooth itself; tethering makes a small network, which it can use. macOS dropped this in version 12.
- It answers only while its page is open on the phone, never over mobile data or a VPN (`LinkKind`).
- A code with six numbers works once; after five wrong tries there is a new one. One computer at a time.
- A browser gives its own encryption only to pages with a certificate, so the page brings TweetNaCl; the phone uses
  Bouncy Castle. Fresh X25519 keys, XSalsa20-Poly1305, numbered messages. **Limit:** someone who controls the network,
  not only listens, could swap the page itself. The app therefore advises against the Wi-Fi of cafés and hotels.
- A locked diary stays locked on the computer until it is opened on the phone. Hidden sections stay hidden.
- Books and cinema (1.5.0, `DeskShelf`, `assets/desk/shelf.js`): a free book goes over packed, as one text; the browser
  splits it into the same paragraphs, so marks fit on both sides. Of an own PDF the phone draws each page as a picture;
  the file itself is never handed over. Posters are fetched by the phone. Own PDFs, films and series are added on the phone.
- When the target becomes API 37, `ACCESS_LOCAL_NETWORK` must be declared and asked for.
- `DeskTest.serve` with `LIFEMINO_DESK=<folder>` keeps the page open for trying it in a browser without a phone.

### Books (1.4.0)

- The free books are inside the app (`assets/books`, made by `scripts/books/make.py`), so they work offline and nobody
  learns what is read. Author and translator died at least 70 years ago; parts by others were taken out. Not used:
  "The Art of Public Speaking" (quotes many people) and Coué's book (translator unknown).
- **A published book file is never changed**, because marks point to the number of a paragraph. A better version of a
  text gets a new id.
- Covers (1.5.0): a painting for each free book from three museums that release their pictures under CC0
  (`scripts/books/covers.tsv`). Cover services were not used: they mostly show modern covers, which are protected.
- PDFs are shown with Android's `PdfRenderer`. Picking words and searching need Android 15; older ones have the
  marker for an area, notes and the pen. The PDF is a row in `media` with the owner `book`, so the media backup copies it.
- Drawings are lines in parts of the page (0 to 10,000), so they fit every screen.
- Left out: chat and meeting other people. It would need accounts, a server and moderation, and would break the promise
  that everything stays on the phone.

### Ported from AnoLife

AnoLife's rules (`ios/AnoCore`) have 95 tests. Each rule is ported together with its tests; a result
that differs is investigated before any expectation is changed. AnoLife belongs to AnoDomino, so
its code can be reused.

Two changes: calendar days become real dates instead of moments at noon, and the number of
decimals comes from Java's currency list, because AnoLife gives every unknown currency two.

## 4. Data model

Every record has `id` (UUID text), `createdAt` and `updatedAt`. Days are text (`2026-12-24`), moments
are UTC milliseconds, amounts are decimal text with a currency code.

The tables are defined in `app/src/main/kotlin/com/anodomino/lifemino/data/Entities.kt`, and each published
version in `app/schemas`. A published schema file is never changed.

- Totals never mix currencies. A starting balance is not income. Loans are neither income nor expense.
- Every change gets a new database version, a saved schema file and a test that upgrades from **every**
  older version with data in it.
- A database that cannot be opened is never deleted or replaced. The app explains the problem and offers
  to save a copy of the file.
- The film list is a separate read-only database shipped with the app. Updating it cannot touch user data.

### Films

Wikidata, CC0, is the source for everybody, without a key or account (D). About 129,000 films have three or more Wikipedia links; all of them are in the list,
and every film from Tanzania, Kenya and Uganda. Search ignores accents and always shows the year.
Missing directors are left blank or shown in another language, never guessed. No posters: title cards
drawn by the app, or the user's own picture.

#### Optional: the user's own TMDB key (D, passed on by the AnoLife session)

Someone with a key for The Movie Database can enter it in the film settings and then also gets posters,
plots, trending and coming films. Everything else works without it.

- The key is checked when saved, encrypted with Android's Keystore, sent only to TMDB, and never put in
  backups or logs. No key is built into the app.
- Watchlist, ratings and reviews are the user's own and stay when the key is removed.
- TMDB's data is kept apart from the user's and deleted after 170 days; the limit is six months.
  Backups contain only TMDB's film number.
- TMDB's logo and notice appear under "Credits", less prominent than Lifemino's own.
- Wikidata links the two sources: on 24 December 2026, 122,304 of the 129,001 films with three or
  more Wikipedia links (95%) had a TMDB number. The others are searched by title and year.
- It is a separate part that can be left out of a release with one switch.

**Risk.** TMDB's [terms](https://www.themoviedb.org/api-terms-of-use) forbid commercial use without a
written agreement, and TMDB alone decides what is commercial. Its [FAQ](https://developer.themoviedb.org/docs/faq)
calls a project commercial if its primary purpose is to create revenue for the owner. While
Lifemino is free, without ads or anything for sale, including the link seems reasonable, but that is
our reading and not TMDB's answer. A user bringing the key does not clearly change the rule.

- **Ask TMDB before Lifemino earns money in any way**, and leave the link out until it agrees. Asking
  before the public release is safer.
- It is never a paid feature and never used to advertise one.
- TMDB also forbids use in connection with AI applications. Adding AI to Lifemino would mean checking
  this first.

## 5. Backups

Two separate backups (D). Users choose where they go through Android's file picker.

### Normal backup: `Lifemino-2026-12-24-201500.lifemino`

- One JSON file: `format` (`lifemino.backup`), `version`, `createdAt`, `appVersion` and the rows of every
  table, including the settings and the **list** of media files, without their contents.
- `version` is the version of the database. An older backup is put into a separate database of its own
  version and upgraded by the same migrations as the app, so there is only one way to upgrade.
- Contains the diary's words (D). A password is therefore offered first; continuing without one
  needs a clear confirmation, because the file would be readable by anyone who has it.
- With a password: AES-256-GCM, key from PBKDF2-SHA256 with 600,000 rounds and a random salt, as in
  AnoLife. A forgotten password cannot be recovered, and the app says so.

### Media backup: a folder

- `Lifemino Media/` holds a `manifest.json` and one file for each photo, video or recording, named after its
  content. An existing name means it is already backed up, so only new files are copied (P).
- With a password, each file is encrypted in blocks, so that long videos do not fill the memory. Names
  are then derived with the key and give nothing away.
- Something deleted in the app stays in the folder until the user chooses "Clean up".
- The normal backup is restored first. Until the media arrive, entries show "Not restored yet".

### Rules for both

1. Read the file back after writing and compare. Only then report success.
2. Before a restore, check everything: format, version, unique ids, values and links between records.
3. Make a safety copy of the current data first, then replace everything in one database transaction.
4. Read every older version. Refuse a newer one with "please update Lifemino".

Android's automatic cloud backup is switched off: it allows 25 MB per app, which photos would soon
exceed, and the user would not see that it had stopped. Lifemino gives a quiet reminder when the
last backup is old. Whether Google Drive accepts a whole folder from the file picker must be tested on
the Pixel; a single file and a folder on the phone are the safe assumption.

## 6. Tests

| Level | Where | When |
|---|---|---|
| Rules (`core`) | Any Linux machine | On every change to them |
| Database, upgrades, backups, screens with Robolectric | Any Linux machine | When affected |
| Real Android on an emulator: file picker, lock, notifications, upgrades | GitHub Actions, Linux | Before giving out a version |
| By hand | Pixel 7 | For each version given out |

Everything runs before a version is given out. No Macs are needed. Failures are reported, not retried
silently, and no test is switched off to get a green result.

**Checked on 24 December 2026** in the development container, with a throwaway project: the Android SDK
installs, a Compose app with a Room 3 database builds, and one screen test and one database test pass. Versions
used: Android Gradle plugin 9.5.3, Gradle 9.8.0, Kotlin 2.4.21, KSP 2.3.16, Compose BOM 2026.12.00,
Room 3.0.3, Robolectric 4.18.1.

**Known limits:** the development container has no hardware virtualisation, so there is no usable emulator in it.
The emulator runs on GitHub Actions. Maven
Central refused the container's downloads for a while (error 429); Google's public mirror worked.

## 7. Google Play

Read on Google's own pages on 24 December 2026:

| Topic | Requirement | Consequence |
|---|---|---|
| [Target API](https://support.google.com/googleplay/android-developer/answer/11926878) | New apps: API 36 since 31 August 2026 | Target 36 |
| [Testing](https://support.google.com/googleplay/android-developer/answer/14151465) | Personal accounts created after 13 November 2023: at least 12 testers, opted in for the preceding 14 days without a break, before production | Recruit about 15 to 20. The internal test has no such condition |
| [Account type](https://support.google.com/googleplay/android-developer/answer/13634885) | "Financial products and services" and health apps **must** use an organisation account, which needs a free D-U-N-S number | **Open, see below** |
| [Financial features](https://support.google.com/googleplay/android-developer/answer/13849271) | Every app fills in this form, even without such features | Describe a private notebook that moves no money |
| [Loans](https://support.google.com/googleplay/android-developer/answer/9876821) | The rules are for apps that lend or arrange loans. Recording one's own loans is not mentioned | Call it "Lent and borrowed"; keep loan wording out of the store page |
| [Health](https://support.google.com/googleplay/android-developer/answer/14738291) | Every app fills in this form. Stress management and mental health count as health features | Mood stays a simple diary label: no scores, advice or health claims |
| [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469) | Always required. Data handled only on the phone need not be declared as collected | Nothing is sent to AnoDomino. With a user's own key, film searches go to TMDB: describe this in the form |
| [Privacy policy](https://support.google.com/googleplay/android-developer/answer/10144311) | Always required, in Play Console and inside the app | Needs a public web page |
| [Photos](https://support.google.com/googleplay/android-developer/answer/14115180) | Broad photo access only for apps that need it | Use the photo picker |

### The account question

Google's examples of financial services are banks, loans, trading, funds and crypto. Lifemino offers none
of these. But its policy defines the term as anything "related to the management or investment of money",
which could be read to include a budget book. I found no page that settles it. Google also recommends an
organisation account for commercial activity, while allowing personal accounts to earn money.

The owner asks Google in writing before the public release (D). The section can be hidden, but not yet left out of a version.

### Steps

1. Owner: create the app in Play Console. The proposed permanent id is `com.anodomino.lifemino`; it cannot
   be changed after the first upload.
2. Signing: the key is kept by the owner, outside the repository, in two safe places.
3. The first APK is installed directly and signed with AnoDomino's own key. If Google Play then signs with
   another key, the Play version cannot be installed over it. To avoid this, choose **"use my own key"** in
   Play App Signing and upload this same key. Otherwise: make both backups, uninstall, install, restore.
4. Privacy policy page, forms, content rating, store texts and pictures.
5. Closed test with the testers, once money and learning are in; collect feedback, which Google asks about.
6. Apply for production; release to a small share of users first.

Before 1.0, a proper trademark search for "Lifemino" is needed. A quick search is not one.

## 8. Money

Free at first (D). A free app can never become a paid one, so any charge must be for extras inside it.
Proposed: a one-time "Lifemino Plus" for new extras only, never for something that was free, and no
ads. TMDB must be asked first (section 4). Accounts that earn money show their full address on Google Play; consider this before charging.

## 9. Content from AnoLife

| Content | Commercial use | Plan |
|---|---|---|
| Four general learning packs | Written for AnoLife | Use after a fact check; they were not reviewed by an expert |
| Catholic faith pack | Written for AnoLife | Only inside the optional section, if at all |
| Quotes | Public-domain texts | Use; confirm that this holds outside the United States |
| Trivia, Wikipedia | CC BY-SA: allowed with credit and the same licence | Later; needs internet |
| TMDB | Non-commercial only | Only with the user's own key, see section 4 |
| Open-Meteo | Non-commercial only | Not used |

## 10. Open points

- Google: does the money section need an organisation account? The owner asks before the public release (D).
- Address of a public privacy page; languages after English; the testers; whether films need online updates.

## 11. Where the project stands

Version 1.5.0 (number 6) is finished: all 24 parts of the Pixel 7 test passed on commit `8a34df6`.

**To go on:** work on `development`, raise `version.properties`, push, wait for the Pixel 7 test, look at its
screenshots, build with `setup.sh` or `setup.bat`, then bring `main` up to the tested commit. The update test in
`device.yml` and `tests/device/run.py` needs a "later version" number above the current one.

**The signing key is not here, on purpose.** The owner keeps it. Without it no new version installs over the old one.

**Only tried on an emulator, never confirmed on a real phone:** fingerprint and face, real camera, microphone and
place, reminders overnight, with battery saver and after a restart, Google Drive as backup folder, typing an own TMDB
key, big or scanned PDFs, drawing and zooming with fingers, sharing to other apps, Bluetooth and hotspot with a real
computer, phones below Android 15 (no picking of words in PDFs there).

**Before a public release:** the money question to Google (section 10), the terms of TMDB, quotes of living people, and
the Christian and Islamic learning packs read by people of the faith.

**Google Play:** everything for the store page is in `store/` (begin with `START-HERE.txt`); the privacy page is
`docs/privacy.html`. New pictures: `StorePictures` with `LIFEMINO_STORE=1 LIFEMINO_SCREENSHOTS=<folder>`.

**Ideas not built:** "continue watching" for series; chat with people who like the same films, which would need
accounts, a server and moderation.
