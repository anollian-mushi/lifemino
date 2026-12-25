"""A small set of hands and eyes for a phone, using nothing but adb."""
import re, subprocess, time, xml.etree.ElementTree as ET

PKG = "com.anodomino.lifemino"

class Failed(Exception): pass

def adb(*args, check=False, timeout=90):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and done.returncode: raise Failed(f"adb {' '.join(args)}: {done.stderr.decode()[-300:]}")
    return done.stdout.decode(errors="replace").strip()

def shell(command, **kw): return adb("shell", command, **kw)

class Node:
    def __init__(self, e):
        self.text, self.desc, self.cls = e.get("text", ""), e.get("content-desc", ""), e.get("class", "")
        self.checked, self.enabled, self.pkg = e.get("checked") == "true", e.get("enabled") == "true", e.get("package", "")
        self.id = e.get("resource-id", "")
        self.box = tuple(map(int, re.findall(r"-?\d+", e.get("bounds", "0 0 0 0"))))
    @property
    def middle(self): return (self.box[0] + self.box[2]) // 2, (self.box[1] + self.box[3]) // 2
    @property
    def visible(self): return self.box[2] > self.box[0] and self.box[3] > self.box[1]
    def __repr__(self): return f"{self.text!r}/{self.desc!r}{self.box}"

def screen():
    for _ in range(6):
        out = shell("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && cat /sdcard/ui.xml")
        if "<hierarchy" in out:
            try: return [Node(e) for e in ET.fromstring(out[out.index("<hierarchy"):] if not out.startswith("<?xml") else out).iter("node")]
            except ET.ParseError: pass
        time.sleep(1)
    raise Failed("the screen could not be read")

def matches(node, what, exact):
    if callable(what): return what(node)
    for value in (node.text, node.desc):
        if value == what or (not exact and what.lower() in value.lower() and value): return True
    return False

def find(what, wait=12, exact=False, last=False):
    end = time.time() + wait
    while True:
        nodes = [n for n in screen() if n.visible]
        # An exact text wins over one that only contains it.
        for strict in ((True,) if exact else (True, False)):
            found = [n for n in nodes if matches(n, what, strict)]
            if found: return found[-1] if last else found[0]
        if time.time() > end: return None
        time.sleep(0.7)

def see(what, wait=12, **kw):
    node = find(what, wait, **kw)
    if node is None: raise Failed(f"not on the screen: {what if not callable(what) else 'the expected field'}")
    return node

def gone(what, wait=6):
    end = time.time() + wait
    while time.time() < end:
        if find(what, 0, exact=True) is None: return
        time.sleep(0.5)
    raise Failed(f"still on the screen: {what}")

def tap_at(x, y): shell(f"input tap {x} {y}"); time.sleep(0.7)
def tap(what, wait=12, **kw): node = see(what, wait, **kw); tap_at(*node.middle); return node
def swipe(up=True, much=900):
    a, b = (1500, 1500 - much) if up else (900, 900 + much)
    shell(f"input swipe 540 {a} 540 {b} 350"); time.sleep(0.8)
def scroll_to(what, tries=8, up=True, **kw):
    for _ in range(tries):
        node = find(what, 0, **kw)
        # Not hidden behind the button or bar at the bottom.
        if node and node.box[3] < 2050 and node.box[1] > 200: return node
        swipe(up)
    node = find(what, 1, **kw)
    if node is None: raise Failed(f"not found by scrolling: {what}")
    return node
def scroll_tap(what, **kw): node = scroll_to(what, **kw); tap_at(*node.middle); return node
def back(times=1):
    for _ in range(times): shell("input keyevent 4"); time.sleep(0.8)
def keyboard_away():
    if "mInputShown=true" in shell("dumpsys input_method | grep mInputShown"): back()
def write(text): shell("input text '" + text.replace(" ", "%s").replace("'", "") + "'"); time.sleep(0.6)
def fill(label, text):
    node = scroll_to(label); tap_at(*node.middle); write(text); keyboard_away()
def shot(name):
    name = re.sub(r"[/:]", "_", name)
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
    open(f"out/{name}.png", "wb").write(data)
    return data
def launch(route=None):
    extra = f" --es route {route}" if route else ""
    shell(f"am start -W -n {PKG}/.MainActivity -a android.intent.action.VIEW{extra}"); time.sleep(1.5)
def clock(text):
    """Sets the time as MMDDhhmmYYYY.ss, and makes sure that the phone does not take the real time back."""
    for _ in range(8):
        shell(f"date {text}"); time.sleep(3)
        now = shell("date +%m%d%H%M").strip()
        # The minute may have changed meanwhile.
        if now[:4] == text[:4] and 0 <= int(now[4:6]) * 60 + int(now[6:8]) - int(text[4:6]) * 60 - int(text[6:8]) <= 1: return
        shell("settings put global auto_time 0; settings put global auto_time_zone 0")
    raise Failed(f"the phone does not keep the time {text}, it is {now}")

def notification(title, action=None):
    """Opens the notifications and taps one, or a button of it. Android may have put several into one group."""
    shell("cmd statusbar expand-notifications"); time.sleep(1.5)
    for _ in range(4):
        node = see(title); nodes = [n for n in screen() if n.visible]
        opened = [n for n in nodes if n.desc.lower().startswith("collapse") and n.box[1] <= node.box[3]]
        button = [n for n in nodes if action and n.text.lower() == action.lower() and n.box[1] >= node.box[1]]
        if button: tap_at(*button[0].middle); time.sleep(1.5); return
        arrows = sorted((n for n in nodes if n.desc.lower().startswith("expand") and n.box[1] > 500), key=lambda n: abs(n.middle[1] - node.middle[1]))
        # Alone, or in a group that is open: a tap reaches the notification itself.
        if not action and (opened or not arrows): break
        if not arrows: break
        tap_at(*arrows[0].middle); time.sleep(1.5)
        if not action:
            node = see(title); break
    if action: raise Failed(f"no button {action} at {title}")
    tap_at(*node.middle); time.sleep(1.5)
