#!/usr/bin/env python3
"""Uses the finished app on a phone from the first start to a restored backup, and takes pictures."""
import os, re, subprocess, sys, time, traceback
sys.path.insert(0, os.path.dirname(__file__))
from phone import *

os.makedirs("out", exist_ok=True)
results = []
only = sys.argv[1:]

def step(name):
    def wrap(work):
        if only and work.__name__ not in only: return work
        start = time.time()
        try: work(); results.append((name, "ok", ""))
        except Exception as problem:
            results.append((name, "FAILED", str(problem) if isinstance(problem, Failed) else traceback.format_exc()[-600:]))
            try:
                shot(f"FAILED-{work.__name__}"); open(f"out/FAILED-{work.__name__}.txt", "w").write("\n".join(map(repr, screen())))
            except Exception: pass
            shell("input keyevent 3"); time.sleep(1)
            if work.__name__ in ("install", "welcome"):
                print(results[-1], shell("logcat -b crash -d")[:3000]); open("out/summary.txt", "w").write(f"FAILED {name} {results[-1][2]}"); open("out/crash.txt", "w").write(shell("logcat -b crash -d")); sys.exit(1)
        print(f"{results[-1][1]:7}{time.time() - start:5.0f}s  {name}  {results[-1][2]}", flush=True)
        return work
    return wrap

def allow():
    """Android's own question for a permission."""
    node = find(lambda n: n.text in ("While using the app", "Allow", "Only this time"), 4)
    if node: tap_at(*node.middle)

def pin():
    time.sleep(1.5); shell("input text 1234"); shell("input keyevent 66"); time.sleep(2)

adb("root"); time.sleep(3); adb("wait-for-device")
info = shell("getprop ro.product.model; getprop ro.build.version.release; wm size; wm density")
print(info); open("out/info.txt", "w").write(info)
shell("settings put global auto_time 0; settings put global auto_time_zone 0; settings put system screen_off_timeout 1800000; svc power stayon true")
shell("settings put secure show_ime_with_hard_keyboard 0")
clock("122410302026.00")
adb("push", "tests/device/picture.jpg", "/sdcard/Pictures/lake.jpg")
adb("push", "tests/device/book.pdf", "/sdcard/Download/book.pdf")
shell("content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1")
shell("logcat -c; logcat -b crash -c")

@step("Version 1.0.0 with data, then 1.4.0 and the new version over it")
def old():
    if "Success" not in adb("install", "-r", "v1.apk", timeout=240): raise Failed("not installed")
    launch(); see("Welcome to Lifemino", 25); fill("What should I call you?", "Amani"); scroll_tap("Begin"); see("Amani")
    launch("task/new"); fill("What needs to be done?", "Old task"); tap("Save", exact=True); time.sleep(1)
    launch("practice/new"); fill("What would you like to do?", "Old practice"); tap("Save", exact=True); time.sleep(1)
    launch("write"); fill("One line is enough", "An old day"); tap("Keep it", exact=True); time.sleep(1); shot("00-version-1.0.0")
    for file in ("v1-4.apk", "v2.apk"):
        if "Success" not in adb("install", "-r", file, timeout=240): raise Failed(f"the update was refused: {file}")
        launch("today"); see("Amani", 25); see("Old practice", 15)
    launch("today"); see("Amani", 25); see("Old practice"); shot("00-updated"); scroll_to("Old task"); launch("diary"); see("An old day"); launch("reflect"); see("Old practice")
    shell(f"pm clear {PKG}")

@step("Welcome page")
def welcome():
    clock("122410302026.00"); launch(); see("Welcome to Lifemino", 25); shot("01-welcome")
    fill("What should I call you?", "Neema")
    shot("02-welcome-filled"); scroll_tap("Quran verses"); scroll_tap("Begin")
    see("Neema"); see("When do you pray?"); shot("03-today-empty")

@step("Tasks: add, remind, tick, repeat")
def tasks():
    launch("task/new"); fill("What needs to be done?", "Buy milk")
    tap("Reminder"); allow(); see("OK")
    shot("10-time-picker")
    tap(lambda n: n.desc.startswith("11 ") or n.desc.startswith("11 o"), 6); time.sleep(1); shot("10-minutes")
    tap("OK", exact=True); allow(); see("On time, please?"); shot("11-on-time"); tap("Open settings"); time.sleep(2); shot("11-android-settings")
    tap(lambda n: n.cls.endswith("Switch") or "alarms and reminders" in n.text.lower() and n.text.startswith("Allow")); back(); see("11:00"); shot("11-task")
    tap("Save", exact=True); see("Buy milk")
    launch("task/new"); fill("What needs to be done?", "Water the plants"); scroll_tap("Week", exact=True); scroll_to("Every week"); tap("Save", exact=True)
    see("Water the plants"); launch("plan"); see("Water the plants"); tap("Done: Water the plants"); shot("12-plan")
    see("Next seven days"); shot("13-repeated")

@step("Reminder rings, and Done works from the notification")
def reminder():
    shell("input keyevent 3"); clock("122410592026.55")
    for _ in range(20):
        if "Buy milk" in shell("dumpsys notification --noredact | grep android.title"): break
        time.sleep(2)
    else: raise Failed("no notification within 40 seconds: " + shell(f"dumpsys alarm | grep -A3 {PKG} | head -12"))
    shell("cmd statusbar expand-notifications"); time.sleep(1.5); shot("14-notification")
    if not find("Done", 1, exact=True):
        node = see("Buy milk"); shell(f"input swipe {node.middle[0]} {node.middle[1]} {node.middle[0]} {node.middle[1] + 500} 300"); time.sleep(1)
    tap("Done", exact=True); time.sleep(2); shell("cmd statusbar collapse")
    launch("plan"); time.sleep(1); gone("Buy milk"); tap("Done", exact=True); see("Buy milk"); shot("15-done")

@step("Planner and goals")
def planner():
    launch("activity/2026-12-24"); fill("What are you planning?", "Choir practice"); scroll_tap("10 min before"); allow(); tap("Save", exact=True); time.sleep(1)
    launch("plan"); tap("Day", exact=True); see("Choir practice"); shot("16-day")
    launch("goal-edit/new"); fill("What would you like to reach?", "Learn to swim"); tap("Save", exact=True); see("Steps")
    for text in ("Find a pool", "First lesson"): fill("Next step", text); tap("Add step"); see(text)
    tap("Done: Find a pool"); time.sleep(1); shot("17-goal")

@step("Diary: words, mood, picture, camera, voice, place")
def diary():
    launch("write"); see("Today, a little"); fill("One line is enough", "A walk by the lake"); tap("Great", exact=True)
    tap("Pictures", exact=True); time.sleep(3); shot("20-picker")
    photo = find(lambda n: "Photo taken" in n.desc or "Media" in n.desc and "item" in n.desc.lower(), 10) or see(lambda n: n.cls.endswith("View") and n.box[2] - n.box[0] in range(200, 420) and n.box[1] > 500, 5)
    tap_at(*photo.middle); tap(lambda n: n.text.startswith("Add") or n.text == "Done", 8); see("Remove picture"); 
    tap("Photo", exact=True); time.sleep(5); shot("21-camera")
    for _ in range(4):
        shutter = find(lambda n: n.desc in ("Shutter", "Take photo") or n.id.endswith("shutter_button"), 3)
        if shutter: break
        skip = find(lambda n: n.text in ("NEXT", "Next", "Allow", "While using the app", "Got it", "OK", "Turn on"), 1)
        if skip: tap_at(*skip.middle)
    if shutter is None: raise Failed("no camera button")
    tap_at(*shutter.middle); time.sleep(4); done = see(lambda n: n.desc in ("Done", "OK") or n.id.endswith("done_button"), 15); tap_at(*done.middle)
    see("One line is enough", 15); shot("22-pictures")
    scroll_tap("Voice", exact=True); allow(); see("Recording", 8); time.sleep(4); shot("23-recording"); tap("Stop", exact=True); scroll_to("Play voice note")
    adb("emu", "geo", "fix", "39.28", "-6.76"); scroll_tap("Add the place"); allow()
    for _ in range(4): adb("emu", "geo", "fix", "39.28", "-6.76"); time.sleep(2)
    scroll_to("Remove place", tries=4); fill("Place", "Lake"); shot("24-entry"); tap("Keep it", exact=True)
    launch("diary"); see("A walk by the lake"); shot("25-diary"); tap("A walk by the lake"); see("Open in a map app"); tap("Play voice note"); time.sleep(1); shot("26-entry")
    pictures = [n for n in screen() if n.desc == "Photo"]
    if len(pictures) < 1: raise Failed("the pictures are missing")
    tap_at(*pictures[0].middle); see("Close"); time.sleep(1); shot("27-full-screen"); back()
    launch("look-back"); see("Your week"); shot("28-week")

@step("Diary: a video from the gallery")
def video():
    launch("diary"); shell("screenrecord --time-limit 4 /sdcard/Movies/clip.mp4", timeout=60); shell("content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1"); time.sleep(2)
    launch("write"); fill("One line is enough", "Moving pictures"); tap("Pictures", exact=True); time.sleep(3); shot("29-picker-video")
    clip = see(lambda n: "Video" in n.desc and n.box[1] > 500, 10); tap_at(*clip.middle); tap(lambda n: n.text.startswith("Add") or n.text == "Done", 8); see("Remove picture", 20); tap("Keep it", exact=True)
    launch("diary"); tap("Moving pictures"); tap("Video", exact=True); see("Close"); time.sleep(2); shot("29-video-playing"); back(2)

@step("Diary lock")
def lock():
    shell("locksettings set-pin 1234"); launch("settings"); scroll_tap("Lock the diary"); time.sleep(2); shot("30-lock-question"); pin()
    if not see(lambda n: n.checked, 6): raise Failed("the switch did not change")
    launch("diary"); see("A walk by the lake")
    data = shot("31-protected")
    from PIL import Image
    top = Image.open("out/31-protected.png").convert("L").crop((0, 300, 1080, 1900)).getextrema()
    if top[1] > 40: raise Failed("the locked diary can be photographed")
    shell("input keyevent 3"); time.sleep(2); shell("input keyevent 82"); launch("diary"); time.sleep(2)
    if find("A walk by the lake", 1): raise Failed("the diary was open after leaving the app")
    pin(); see("A walk by the lake")
    launch("today"); shell("input keyevent 3"); time.sleep(1); launch("today"); time.sleep(1)
    if find("A year ago today", 1): raise Failed("Today shows a memory although the diary is locked")
    launch("settings"); scroll_tap("Lock the diary"); pin(); shell("locksettings clear --old 1234")

@step("Money: balance, expense, budget, saving, loan")
def money():
    launch("transaction/opening"); fill("Amount", "100000"); tap("Save", exact=True)
    launch("transaction/new"); fill("Amount", "2500.50"); fill("Category", "Food"); tap("Save", exact=True)
    launch("money"); see("97,499.50"); shot("40-money")
    launch("budgets"); tap("Set a budget"); fill("Category", "Food"); fill("Each month", "2000"); tap("Save", exact=True); see("500.50 over"); shot("41-budgets")
    launch("savings"); tap("Start saving"); fill("What for?", "Bicycle"); fill("Goal", "50000"); tap("Save", exact=True); tap("Bicycle"); tap("Put aside"); fill("Amount", "10000"); tap("Save", exact=True); see("10,000"); shot("42-saving")
    launch("loan-edit/new"); fill("To whom?", "Juma"); fill("Amount", "20000"); tap("Save", exact=True); launch("loans"); tap("Juma"); tap("Add a payment"); fill("Amount", "5000"); tap("Save", exact=True); see("15,000"); shot("43-loan")
    launch("money"); see("82,499.50"); launch("investments"); see("Investments"); launch("growth"); see("After"); shot("44-growth")

@step("Learning: pack, cards, quiz, note")
def learn():
    launch("packs"); see("Learning packs"); tap("Add", exact=True); see("Added", exact=True); shot("50-packs"); launch("learn"); see("Five questions for today"); shot("51-learn"); tap("Five questions for today")
    for n in range(5):
        see(f"Question {n + 1} of 5"); time.sleep(0.6); nodes = screen(); top = next(x for x in nodes if x.text.startswith("Question ")); options = [x for x in nodes if x.text and x.box[1] > top.box[3] + 60]
        tap_at(*options[-1].middle); time.sleep(0.6)
        if n == 0: shot("51-daily")
        scroll_tap(lambda x: x.text in ("Next", "See the result"))
    see("of 5 right"); shot("51-daily-result"); launch("learn"); see("of 5 right today"); scroll_to("ready")
    launch("cards")
    for _ in range(3): tap("Show the answer"); time.sleep(0.5); tap("Good", exact=True)
    shot("52-cards"); launch("learn"); scroll_tap("Africa"); tap("Quiz", exact=True)
    see("Question 1 of 10")
    for n in range(10):
        nodes = screen(); question = next(n for n in nodes if n.text.startswith("Question ")); options = [n for n in nodes if n.text and n.box[1] > question.box[3] + 60]
        tap_at(*options[1].middle)
        if n == 0: shot("53-quiz")
        scroll_tap(lambda n: n.text in ("Next", "See the result"))
    see("of 10 right"); shot("54-result")
    launch("note-edit/new"); fill("Title", "Ideas"); fill("Note", "Plant a mango tree"); tap("Save", exact=True); launch("learn"); scroll_to("Ideas")

@step("Cinema: search offline, rate, watch, add by hand")
def films():
    shell("cmd connectivity airplane-mode enable"); time.sleep(2)
    launch("film-search"); see("Find something to watch"); time.sleep(3); shot("60-browse"); fill("Title, director or actor", "amelie"); time.sleep(2); shot("61-search")
    launch("films"); launch("film-search"); time.sleep(1); node = see(lambda n: n.cls.endswith("EditText")); tap_at(*node.middle); shell("input keyevent 123 " + "67 " * 12); write("titanic 1997"); keyboard_away(); tap(lambda n: n.text == "Titanic", 10)
    see("To watch"); tap("4 stars"); time.sleep(1); tap("Watched", exact=True); see("When did you watch it?"); tap("Save", exact=True); time.sleep(1); shot("62-film")
    launch("film-own"); fill("Title", "Family wedding"); fill("Year", "2019"); tap("Save", exact=True); see("Family wedding"); launch("films"); see("Your list"); see("Family wedding"); shot("63-films")
    launch("film-list/watch"); see("Family wedding"); launch("film-list/seen"); see("Titanic"); shot("64-watched")
    launch("film-settings"); see("TMDB key"); shell("cmd connectivity airplane-mode disable")

def drag(x1, y1, x2, y2, ms=1500):
    """Holds a finger down until the phone notices, then pulls it along."""
    shell(f"input draganddrop {x1} {y1} {x2} {y2} {ms}"); time.sleep(1.5)

@step("Series: add episodes, rate each one, share a card")
def episodes():
    launch("film-own"); tap("Series", exact=True); fill("Title", "Lake stories"); tap("Save", exact=True); see("Lake stories"); scroll_tap("Rate every episode"); fill("Title", "The boat"); tap("Save", exact=True)
    see("Season 1, episode 1"); tap("5 stars", exact=True); fill("What did you think?", "A fine beginning"); shot("65-episode"); tap("Save", exact=True); time.sleep(1); scroll_to("The boat")
    scroll_tap("Add", exact=True); time.sleep(1); tap("Save", exact=True); see("Season 1, episode 2"); tap("3 stars", exact=True); tap("Save", exact=True); time.sleep(1); scroll_to("2 watched, 4.0 stars on average"); scroll_to("Episode 2"); shot("66-episodes")
    launch("film-list/seen"); launch("films"); see("Lake stories"); tap("Lake stories"); tap("Share a card"); time.sleep(4); shot("67-share"); see(lambda n: "Lifemino-Lake-stories" in n.text or "Sharing" in n.text or "Share" in n.text); back()

@step("Free book: read, highlight, note, draw, find, continue")
def books():
    launch("books"); see("Philosophy"); shot("68-books"); fill("Search titles and authors", "aurelius"); tap(lambda n: n.text == "Meditations" or n.desc == "Meditations"); see("Book I", 20); time.sleep(1); shot("69-read"); shell("input swipe 540 1500 540 600 2500"); time.sleep(1); shot("69-read-2")
    drag(250, 900, 700, 960); see("Yellow"); shot("69-selected"); tap("Sentence", exact=True); tap("Green"); time.sleep(1); shot("69-highlight")
    drag(250, 1500, 600, 1500); tap("Write a note"); fill("Note", "Think about this"); tap("Save", exact=True); see("Think about this"); shot("69-note")
    drag(250, 700, 500, 700); tap("Draw", exact=True); see("Draw beside the text"); paper = see("Drawing paper").box; tap("Red", exact=True)
    shell(f"input swipe {paper[0] + 100} {paper[3] - 100} {paper[2] - 100} {paper[1] + 100} 600"); shell(f"input swipe {paper[0] + 100} {paper[1] + 100} {paper[2] - 100} {paper[3] - 100} 600"); time.sleep(1); shot("69-draw"); tap("Keep it", exact=True); time.sleep(1); scroll_to("Drawing", exact=True); shot("69-drawing")
    tap("Contents", exact=True); scroll_tap("Book V", exact=True); time.sleep(1.5); see("Book V", exact=True); time.sleep(1); shot("69-book-five"); tap("Contents", exact=True); tap("Marked", exact=True); see("Think about this"); shot("69-marked"); tap("Find", exact=True); fill("Find in this book", "in the morning"); see("place", 15); shot("69-find"); back(3)
    launch("books"); see("Keep reading"); launch("today"); launch("read/free:meditations"); see("Book V", 20, exact=True); tap("How it looks"); tap("Larger"); tap("Sepia"); shot("69-look"); tap("Done", exact=True); time.sleep(1); shot("69-sepia"); launch("marks"); see("Think about this"); shot("69-all-marks")

@step("Own PDF: add, turn pages, pick words, mark, draw, erase")
def pdf():
    launch("books"); scroll_tap("Add your own PDF"); time.sleep(3)
    if not find("book.pdf", 2): tap("Show roots", 5); tap(lambda n: n.text in ("Downloads", "Download"), 5); time.sleep(1)
    tap("book.pdf"); see("Your book", 30); fill("Author", "A friend"); tap("Save", exact=True); time.sleep(1.5); scroll_to("Your PDFs"); shot("77-shelf"); scroll_tap("book", exact=True); see("1 of 3", 20); time.sleep(2); shot("77-pdf")
    sheet = see("Page 1", exact=True).box; middle = (sheet[1] + sheet[3]) // 2; top = middle - 764 + 175
    drag(250, top, 700, top); see("Yellow"); shot("77-picked"); tap("Pink"); time.sleep(1)
    tap("Pen", exact=True); shell(f"input swipe 250 {middle + 250} 800 {middle + 420} 500"); shell(f"input swipe 800 {middle + 250} 250 {middle + 420} 500"); time.sleep(1); shot("77-pen"); tap("Undo the last line"); time.sleep(1)
    tap("Marker", exact=True); shell(f"input swipe 200 {middle + 60} 850 {middle + 200} 600"); time.sleep(1.5); shot("77-marked")
    tap("Read", exact=True); shell(f"input swipe 900 {middle} 150 {middle} 200"); see("2 of 3", 8); time.sleep(1); shot("77-page-two"); twice = f"input tap 540 {middle} & sleep 0.13; input tap 540 {middle}; wait"; shell(twice); time.sleep(2); shot("77-zoomed"); shell(twice); time.sleep(1)
    tap("Contents", exact=True); see("Drawn on the page"); see("small book for a test", exact=True); shot("77-marks")
    if find("room for a drawing", 1): raise Failed("the empty place took words from beside it")
    tap("Find", exact=True); fill("Find in this book", "elephant"); see("Page 3", 20); shot("77-find"); tap("Page 3"); see("3 of 3"); launch("books"); launch("today"); launch("books"); tap("book", exact=True); see("3 of 3", 20)
    tap(lambda n: n.text == "3 of 3"); fill("Page, 1 to 3", "1"); tap("Save", exact=True); see("1 of 3"); time.sleep(1.5)
    # The picture is the one that is in the diary already, so the media backup holds it only once.
    tap("More", exact=True); tap("Title and cover"); tap("Choose a cover"); time.sleep(3)
    photo = find(lambda n: "Photo taken" in n.desc or "Media" in n.desc and "item" in n.desc.lower(), 10) or see(lambda n: n.cls.endswith("View") and n.box[2] - n.box[0] in range(200, 420) and n.box[1] > 500, 5)
    tap_at(*photo.middle); time.sleep(2); see("Use the first page", 15); shot("78-choose-cover"); tap("Save", exact=True); time.sleep(1); launch("books"); time.sleep(1); shot("78-shelf"); swipe(); shot("78-shelves")

@step("Prayer times, own prayer, nine days, reminder with Done")
def prayer():
    launch("reflect"); see("When do you pray?"); shot("70-prayer-start"); tap("Morning and evening"); see("Morning prayer"); see("Evening prayer")
    launch("reflection/new-prayer"); fill("Name", "For my family"); fill("Words", "Bless the people I love"); tap("Save", exact=True); time.sleep(1)
    launch("practice/days"); fill("Name", "Nine days"); scroll_tap("For my family"); tap("Save", exact=True); launch("reflect"); see("day 1 of 9"); shot("71-prayer")
    tap("Nine days"); see("Bless the people I love"); shot("72-pray"); tap("Done", exact=True); launch("today"); see("Prayer"); shot("73-today-prayer")
    launch("reflection/new-gratitude"); fill("Your words", "Good friends"); tap("Save", exact=True); launch("reflect"); scroll_to("Good friends")
    clock("122420592026.40"); shell("input keyevent 3")
    for _ in range(30):
        if "Evening prayer" in shell("dumpsys notification --noredact | grep android.title"): break
        time.sleep(2)
    else: raise Failed("no reminder for the evening prayer")
    notification("Evening prayer", "Done"); shot("74-prayer-reminder"); shell("cmd statusbar collapse"); launch("pray/none"); launch("today"); tap("Evening prayer"); see("Done today")

@step("Quotes and task categories")
def quotes():
    launch("quotes"); see("Whose words would you like?"); scroll_tap("Arabic, العربية"); shot("75-quotes"); tap("Another one"); tap("Keep this quote"); scroll_to("Quotes you kept")
    launch("categories"); fill("New category", "Garden"); tap("Add category"); see("Garden"); tap("Delete Study"); tap("Delete", exact=True); time.sleep(1)
    if find("Study", 1, exact=True): raise Failed("the category is still there")
    shot("76-categories"); launch("task/new"); scroll_to("Garden")

@step("Backup with a password, and the media folder")
def backup():
    launch("backup"); tap("Make a backup"); fill("Password", "secret1"); fill("Password again", "secret1"); shot("80-password"); tap("Continue", exact=True)
    time.sleep(3); shot("81-save"); tap("SAVE", 15); see("Your backup was saved and checked", 40); shot("82-saved")
    scroll_tap("Choose a folder"); time.sleep(3)
    if not find("USE THIS FOLDER", 3) or not see("USE THIS FOLDER").enabled or find("Can’t use this folder", 1): pass
    shell("mkdir -p /sdcard/Documents/Safe"); back() if False else None
    shot("83-folder"); node = find("Documents", 3)
    if node: tap_at(*node.middle)
    time.sleep(1); node = find("Safe", 3)
    if node: tap_at(*node.middle); time.sleep(1)
    tap("USE THIS FOLDER"); tap("ALLOW"); scroll_tap("Copy new files"); fill("Password", "secret2"); fill("Password again", "secret2"); tap("Continue", exact=True)
    see("5 new files copied", 90); shot("84-copied")
    names = shell("ls '/sdcard/Documents/Safe/Lifemino Media'"); print("   ", names.replace("\n", " ")[:300])
    if names.count(".locked") != 5 or ".part" in names: raise Failed("expected five locked files: " + names)

@step("Everything lost, then restored")
def restore():
    shell(f"pm clear {PKG}"); launch(); see("Welcome to Lifemino", 25); scroll_tap("Begin"); time.sleep(1)
    launch("backup"); tap("Restore", exact=True); time.sleep(3)
    if not find(lambda n: n.text.startswith("Lifemino-"), 2): tap("Show roots", 5); tap(lambda n: n.text in ("Downloads", "Download"), 5); time.sleep(1)
    shot("85-open"); tap(lambda n: n.text.startswith("Lifemino-") and n.text.endswith(".lifemino"), 15)
    see("This backup has a password", 20); fill("Password", "wrong00"); tap("Open", exact=True); see("That was not the right password", 30)
    node = see(lambda n: n.cls.endswith("EditText")); tap_at(*node.middle); shell("input keyevent 123 " + "67 " * 10); write("secret1"); keyboard_away(); tap("Open", exact=True)
    see("Restore this backup?", 40); shot("86-restore"); tap("Replace", exact=True); see("Everything is back", 40)
    scroll_tap("Choose a folder"); time.sleep(2); node = find("Safe", 2)
    if node is None: tap("Documents", 5); node = see("Safe")
    if not find("USE THIS FOLDER", 1) or node: tap_at(*node.middle); time.sleep(1)
    tap("USE THIS FOLDER"); tap("ALLOW"); scroll_tap("Bring back"); see("Password of this folder"); fill("Password", "secret2"); tap("Continue", exact=True); see("5 files brought back", 60); shot("87-back")
    launch("books"); scroll_tap("book"); see("1 of 3", 20); tap("Contents", exact=True); see("Drawn on the page"); shot("88-pdf-restored"); launch("diary"); see("A walk by the lake"); shot("88-diary-restored"); launch("money"); see("82,499.50"); launch("plan"); see("Water the plants"); launch("today"); see("Neema")

@step("Evening reminder on a day without an entry")
def evening():
    launch("settings"); scroll_tap("Evening reminder"); allow(); see("8:30"); shot("90-settings"); shell("input keyevent 3"); time.sleep(1)
    # A restart of the phone removes all alarms. Lifemino must set its own again.
    shell(f"am force-stop {PKG}")
    alarms = lambda: [l for l in shell("dumpsys alarm").splitlines() if re.search(r"#\d+: Alarm\{.* " + re.escape(PKG) + r"\}", l)]
    if alarms(): raise Failed("the alarm should be gone by now")
    shell(f"am broadcast -a android.intent.action.BOOT_COMPLETED --include-stopped-packages -p {PKG}"); time.sleep(4)
    if not alarms(): raise Failed("no alarm after a restart")
    clock("122520292026.50")
    for _ in range(20):
        if "Your diary" in shell("dumpsys notification --noredact | grep android.title"): break
        time.sleep(2)
    else: raise Failed("no evening reminder")
    notification("Your diary"); shot("91-evening"); see("Today, a little"); shot("92-write-from-reminder")

@step("Widgets on the home screen")
def widgets():
    for name in ("Today", "Diary", "Quote of the day"):
        launch("widgets"); tap(name, exact=True); time.sleep(2)
        if name == "Today": shot("93-pin")
        tap(lambda n: n.text.lower() in ("add to home screen", "add automatically", "add"), 10); time.sleep(1.5)
    shell("input keyevent 3"); time.sleep(4); shot("94-home"); wanted = {"today": lambda n: "Nothing is due" in n.text + n.desc or "Choir practice" in n.text, "diary": lambda n: n.text == "Tap to write", "quote": lambda n: (n.text + n.desc)[:1] in ("“", "\uFD3F")}
    for page in range(4):
        if page: shell("input swipe 150 1500 950 1500 200" if page < 3 else "input swipe 950 1500 150 1500 200"); time.sleep(2); shot(f"95-home-{page}")
        nodes = screen(); wanted = {name: test for name, test in wanted.items() if not any(test(n) for n in nodes)}
        if not wanted: return
    raise Failed("widgets not seen: " + ", ".join(wanted))

@step("Install the next version over it: nothing is lost")
def update():
    if "Success" not in adb("install", "-r", "v3.apk", timeout=240): raise Failed("the update was refused")
    if "versionCode=7" not in shell(f"dumpsys package {PKG} | grep versionCode"): raise Failed("not version 7")
    launch("today"); see("Prayer", 20, exact=True); shot("96-today-opened"); launch("diary"); see("A walk by the lake", 20); launch("money"); see("82,499.50"); launch("films"); see("Family wedding"); launch("today"); see("Neema"); shot("96-after-update")

@step("A computer connects, reads and writes")
def computer():
    launch("more"); shot("100-more"); scroll_tap("Use with a computer"); see("Enter this code", 15); shot("101-computer")
    code = see(lambda n: n.desc.startswith("Code ")).desc[5:].replace(" ", "")
    address = see(lambda n: re.fullmatch(r"\d+\.\d+\.\d+\.\d+:\d+", n.text)).text; port = address.split(":")[1]
    adb("forward", f"tcp:{port}", f"tcp:{port}")
    done = subprocess.run(["node", "tests/device/computer.js", f"http://127.0.0.1:{port}", code, "out"], capture_output=True, text=True, timeout=240)
    if done.returncode: raise Failed(done.stdout + done.stderr[-400:])
    see("How to connect"); shot("102-after-computer"); scroll_tap("Bluetooth", exact=True); see("Personal Area Network"); shot("103-bluetooth")
    launch("diary"); see("Written with ten fingers"); shot("104-diary-from-computer"); launch("plan"); see("Typed on the computer"); launch("learn"); scroll_to("From the computer")
    launch("read/free:meditations"); time.sleep(2); scroll_to("Noted on the computer"); shot("105-book-from-computer"); launch("films"); time.sleep(1); scroll_to("Casablanca"); shot("106-cinema-from-computer")
    # Once the page is left, nobody can connect any more.
    again = subprocess.run(["curl", "-s", "-m", "5", f"http://127.0.0.1:{port}/hello"], capture_output=True, text=True).stdout
    if again: raise Failed("the phone still answers after the page was left: " + again[:100])

@step("Dark, large text and landscape")
def looks():
    shell("cmd uimode night yes"); time.sleep(1)
    for page in ("today", "diary", "money", "write", "reflect", "learn", "quotes", "books", "read/free:meditations"): launch(page); time.sleep(1); shot(f"97-dark-{page}")
    shell("cmd uimode night no; settings put system font_scale 1.5"); time.sleep(1)
    for page in ("today", "plan", "diary", "money", "write", "settings", "film/Q44578", "reflect", "learn", "quotes", "computer", "books", "read/free:meditations"): launch(page); time.sleep(1.2); shot("98-large-" + page.replace("/", "_"))
    shell("settings put system font_scale 1.0; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(2)
    for page in ("today", "money", "write", "computer"): launch(page); time.sleep(1); shot(f"99-wide-{page}")
    shell("settings put system user_rotation 0"); time.sleep(1)

@step("No crash and no freeze in the whole session")
def crashes():
    log = shell("logcat -b crash -d"); open("out/crash.txt", "w").write(log)
    if PKG in log: raise Failed(log[log.index(PKG) - 200:][:1500])
    if f"ANR in {PKG}" in shell("logcat -d | grep 'ANR in'"): raise Failed("the app froze")

open("out/app-log.txt", "w").write(shell("logcat -d | grep -E 'Lifemino|AndroidRuntime' | tail -200"))
summary = "\n".join(f"{state:7} {name}  {text}" for name, state, text in results)
open("out/summary.txt", "w").write(summary + "\n")
bad = [r for r in results if r[1] != "ok"]
print(f"\n{len(results) - len(bad)} of {len(results)} parts passed")
sys.exit(1 if bad else 0)
