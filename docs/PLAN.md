# Lifemino: plan

Status: proposal of 24 December 2026, waiting for the owner's go-ahead. No app code exists yet.
**D** = decided by the owner. **P** = proposed here, not confirmed.

Lifemino is a private life app for Android: tasks, money, learning, diary, films and reflection in
one place, on the phone, without an account. (D)

## 1. Versions

| Version | Contents |
|---|---|
| **0.1, first installable** | Today page; tasks, planner and goals; diary with text, photos, mood and lock; both backups |
| 0.2 | Money: transactions, budgets, savings, investments, lent and borrowed. Diary: voice, video, place, weekly look back, widgets |
| 0.3 | Learning: notes, flashcards, quizzes, packs |
| 0.4 | Films, from a list inside the app; optional TMDB link for users with their own key |
| 0.5 | Reflection and prayer, optional and off at first |
| 1.0 | Public release |

All of this is P, except that every area is included in the end (D). The hand-over suggested money
before the diary. I put the diary first because it is what makes Lifemino different, and because
money depends on an open question about the Play account (section 7).

**0.1 is finished when** the owner's test phone, a Pixel 7, can: install it from Google Play's
internal test; add, repeat and tick tasks with reminders; plan a day; add a diary entry with one line
or one photo; lock the diary; make both backups; and restore them on an emptied app.

Not in 0.1: money, learning, films, widgets, voice, video, place, AI, accounts, purchases.
**0.1 has no internet permission**, so Android itself guarantees that it sends nothing.

## 2. Design

- Bottom bar: **Today, Plan, Diary, Money, More**. Learn, Films and Reflect are under More. Until
  Money exists, its place stays out; nothing shows an empty promise. Plain names, no "Ano" prefix (D).
- Colours: navy `#130E43`, orange `#E5941F`, indigo `#2E2590`. Orange is not used for text on white;
  its contrast is only 2.5. Light and dark mode from the start.
- The company logo is used only as cut from the owner's artwork, letters never separated from the
  panel (D). Lifemino needs its own icon; I will propose one with 0.1.
- English first, with all text in resource files so that translations can follow.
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

| Module | Contents | Rule |
|---|---|---|
| `core` | Rules: repetition, reminders, money, scheduling, backup format | Plain Kotlin, no Android |
| `data` | Room database, media files, backup reading and writing | The only module that writes user data |
| `app` | Compose screens, notifications, widgets | Talks to `data` through stores that check, save and report failure |

- Kotlin, Compose with Material 3, Room 3, WorkManager, later Glance. No analytics or ads libraries.
- Oldest Android: 9 (API 28). Compiled against 37.1, which current Compose requires. Target API 36,
  today's Play minimum; move to 37 before 1.0.
- Ticking a task changes the screen at once. Saving, reminders and widgets follow. If saving fails, the
  tick goes back and the user is told.
- Reminders are normally allowed to be a few minutes late. Exact ones use `SCHEDULE_EXACT_ALARM`, which
  the user grants. `USE_EXACT_ALARM` is reserved by Google for alarm and calendar apps.
- Reminders are planned again after a restart, an update and a change of time zone.
- Photos come through Android's photo picker, which needs no permission. They are copied into the app,
  so that deleting the original does not empty the diary.

### Ported from AnoLife

AnoLife's rules (`ios/AnoCore`) have 95 tests. Each rule is ported together with its tests; a result
that differs is investigated before any expectation is changed. AnoLife belongs to AnoDomino, so
its code can be reused.

Two changes: calendar days become real dates instead of moments at noon, and the number of
decimals comes from Java's currency list, because AnoLife gives every unknown currency two.

## 4. Data model

Every record has `id` (UUID text), `createdAt` and `updatedAt`. Days are text (`2026-12-24`), moments
are UTC milliseconds, amounts are decimal text with a currency code.

| Version | Tables |
|---|---|
| 0.1 | `task` (priority, category, due day, reminder, repetition, next occurrence), `activity`, `goal`, `milestone`, `diary_entry` (day, moment, text, mood, question answered), `media` (entry, type, SHA-256, size, position, description) |
| 0.2 | `money_transaction`, `repeating_payment`, `budget`, `saving`, `contribution`, `investment`, `loan`, `repayment`; place fields on `diary_entry` |
| 0.3 | `subject`, `note`, `card`, `review`, `quiz`, `question`, `attempt`, `study_session` |
| 0.4 | `film` (Wikidata number, own copy of title and year, or added by hand), `viewing`, `film_list` |
| 0.5 | `reflection`, `practice`, `practice_day` |

- Totals never mix currencies. A starting balance is not income. Loans are neither income nor expense.
- Every change gets a new database version, a saved schema file and a test that upgrades from **every**
  older version with data in it.
- A database that cannot be opened is never deleted or replaced. The app explains the problem and offers
  to save a copy of the file.
- The film list is a separate read-only database shipped with the app. Updating it cannot touch user data.

### Films (0.4)

Wikidata, CC0, is the source for everybody, without a key or account (D). About 129,000 films have three or more Wikipedia links; the final cut depends on
the size of the file, which has not been measured. Search ignores accents and always shows the year.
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

- One JSON file: `format` (`lifemino.backup`), `version`, `createdAt`, `appVersion`, then one list per
  table, the settings, and the **list** of media files (hash, size, type) without their contents.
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
- Either backup can be restored first. Until the media arrive, entries show "photo not restored yet".

### Rules for both

1. Write to a temporary file, close it, read it back and compare. Only then report success.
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

**Known limits:** the container has no hardware virtualisation, so there is no usable emulator in it.
GitHub Actions has not been tried in this repository; proving it is the first building step. Maven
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
| [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469) | Always required. Data handled only on the phone need not be declared as collected | "No data collected" for 0.1. Check again when the TMDB link sends searches to TMDB |
| [Privacy policy](https://support.google.com/googleplay/android-developer/answer/10144311) | Always required, in Play Console and inside the app | Needs a public web page |
| [Photos](https://support.google.com/googleplay/android-developer/answer/14115180) | Broad photo access only for apps that need it | Use the photo picker |

### The account question

Google's examples of financial services are banks, loans, trading, funds and crypto. Lifemino offers none
of these. But its policy defines the term as anything "related to the management or investment of money",
which could be read to include a budget book. I found no page that settles it. Google also recommends an
organisation account for commercial activity, while allowing personal accounts to earn money.

Proposal: ask Play support in writing before 0.2 is built. If AnoDomino is a registered business, an
organisation account would remove the doubt, and the 12-tester rule applies only to personal
accounts. If Google says no to a personal account, 0.1 is unaffected because it has no money section.

### Steps

1. Owner: create the app in Play Console. The proposed permanent id is `com.anodomino.lifemino`; it cannot
   be changed after the first upload.
2. Signing: Google keeps the app key (Play App Signing). The upload key is stored as a GitHub secret, with
   an offline copy kept by the owner. Neither ever goes into chat or the repository.
3. Internal test for the Pixel 7 from 0.1 on. Installing files directly is avoided: they would carry
   another signature, so changing to the Play version later would mean uninstalling and losing data.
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

## 10. Open questions

For the owner now:

1. Is AnoDomino a registered business? (Section 7)
2. Is 0.1 right with tasks and diary first, and money in 0.2?

Later: address of the privacy page; which languages after English; the testers; whether the optional
section should offer several faiths or only neutral practices; whether films need online updates.
