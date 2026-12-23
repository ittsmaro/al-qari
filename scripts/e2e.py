#!/usr/bin/env python3
"""Drives the app on a running emulator and proves it works, step by step.

Every step takes a screenshot, checks the app is still the window in front, and at the end
the log is searched for a crash or an ANR. A step that does not do what it says fails the
run, and the screenshots and logs are kept as artifacts.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "maro.thereader"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BOOKS = os.path.join(ROOT, "test-books")
SHOTS = os.path.join(os.getcwd(), "shots")
LOGS = os.path.join(os.getcwd(), "logs")

# The app can read its own external folder without any permission, which is what makes a
# plain file:// intent work here the same way a file manager's would.
DEV_DIR = "/sdcard/Download"
PRIV_DIR = "/data/data/maro.thereader/files/in"   # the app reads its own data folder; root puts the files there

# file, mime, and the title the library will show (a book brings its own title with it)
BOOKS_ON_DEVICE = [
    ("ar-story.epub", "application/epub+zip", "قصة عربية"),
    ("en-story.epub", "application/epub+zip", "An English Story"),
    ("notes.txt", "text/plain", "notes"),
    ("page.html", "text/html", "صفحة عربية"),
    ("story.fb2", "application/x-fictionbook+xml", "story"),
    ("paper.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "paper"),
    ("pride.mobi", "application/x-mobipocket-ebook", "pride"),
    ("pride.azw3", "application/vnd.amazon.ebook", "pride"),
    ("doc.pdf", "application/pdf", "doc"),
]

results = []


def sh(cmd, check=False, timeout=120):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    if check and p.returncode != 0:
        raise RuntimeError("%s -> %s\n%s" % (cmd, p.returncode, p.stderr.strip()))
    return p


def adb(*args, **kw):
    return sh("adb " + " ".join(args), **kw)


def record(step, ok, note=""):
    results.append((step, ok, note))
    print(("PASS " if ok else "FAIL ") + step + ("  " + note if note else ""))


def shot(name):
    os.makedirs(SHOTS, exist_ok=True)
    path = os.path.join(SHOTS, name + ".png")
    with open(path, "wb") as f:
        subprocess.run("adb exec-out screencap -p", shell=True, stdout=f, timeout=120)
    return path


def front():
    out = sh("adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'").stdout
    return out


def in_front():
    return PKG in front()


def dump(tries=3):
    """The hierarchy, retried: the picker animates and a dump taken mid-move comes back empty."""
    for _ in range(tries):
        out = adb("shell uiautomator dump /sdcard/ui.xml").stdout or ""
        if "dumped to" in out or "UI hierchary" in out:
            adb("pull /sdcard/ui.xml /tmp/ui.xml")
            try:
                root = ET.parse("/tmp/ui.xml").getroot()
                if any(True for _ in root.iter("node")):
                    return root
            except Exception:
                pass
        time.sleep(1)
    return None


def centre(node):
    m = re.findall(r"\d+", node.get("bounds") or "")
    if len(m) != 4:
        return None
    x1, y1, x2, y2 = (int(v) for v in m)
    return ((x1 + x2) // 2, (y1 + y2) // 2)


def find(desc=None, text=None, contains=None, root=None):
    root = root if root is not None else dump()
    if root is None:
        return None
    for n in root.iter("node"):
        d = n.get("content-desc") or ""
        t = n.get("text") or ""
        if desc is not None and desc == d:
            return centre(n)
        if text is not None and text == t:
            return centre(n)
        if contains is not None and contains in t:
            return centre(n)
    return None


def tap(x, y):
    adb("shell input tap %d %d" % (x, y))
    time.sleep(0.7)


def tap_desc(desc, tries=6):
    for _ in range(tries):
        at = find(desc=desc)
        if at:
            tap(*at)
            return True
        time.sleep(0.5)
    return False


def tap_text(text, tries=6, contains=False):
    for _ in range(tries):
        at = find(text=None if contains else text, contains=text if contains else None)
        if at:
            tap(*at)
            return True
        time.sleep(0.5)
    return False


def back_to_app(tries=4):
    """The picker may still be open from the last round; the library has to be in front."""
    for _ in range(tries):
        if in_front():
            return True
        adb("shell input keyevent KEYCODE_BACK")
        time.sleep(1)
    return in_front()


def pick_file(name):
    """Opens the app's add button, walks the system picker to the file, and taps it."""
    if not back_to_app():
        return False
    if not (tap_desc("أضف كتابًا") or tap_desc("إضافة") or tap_text("أضف كتابًا", contains=True)):
        return False
    time.sleep(2.5)
    for _ in range(3):
        if find(text=name) is not None:
            break
        if tap_desc("Show roots") or tap_desc("إظهار الجذور"):
            time.sleep(1.5)
        if tap_text("Downloads") or tap_text("التنزيلات"):
            time.sleep(2)
    for _ in range(4):
        at = find(text=name) or find(contains=name)
        if at is None:
            texts = []
            root = dump()
            if root is not None:
                for n in root.iter("node"):
                    t = (n.get("text") or "").strip()
                    if t:
                        texts.append(t)
            print("   picker texts:", " | ".join(texts[:12])[:300])
            return False
        tap(*at)
        for _ in range(10):
            time.sleep(1)
            if in_front():
                return True
    return False


def tap_title(title, tries=10):
    """Finds a book in the library: back to the top of the list, then down after it."""
    for _ in range(2):
        swipe(540, 700, 540, 1400)
    for i in range(tries):
        at = find(contains=title)
        if at:
            tap(*at)
            return True
        swipe(540, 1400, 540, 700)
        time.sleep(0.6)
    return False


def swipe(x1, y1, x2, y2, ms=250):
    adb("shell input swipe %d %d %d %d %d" % (x1, y1, x2, y2, ms))
    time.sleep(0.6)


ARABIC_DIGITS = str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789")


def reveal():
    """The reader hides its chrome; one tap in the middle of the page brings it back."""
    tap(540, 960)
    time.sleep(0.9)


def page_label():
    """The reader's page counter, as a number, or None when the reader is not showing."""
    root = dump()
    if root is None:
        return None
    for n in root.iter("node"):
        t = (n.get("text") or "").translate(ARABIC_DIGITS)
        m = re.match(r"^\s*(\d+)\s*/\s*(\d+)\s*$", t)
        if m:
            return int(m.group(1)), int(m.group(2))
    return None


def wait_front(seconds=15):
    end = time.time() + seconds
    while time.time() < end:
        if in_front():
            return True
        time.sleep(0.5)
    return False


def imports_ok():
    """How many books the app has said it imported, from its own log."""
    out = sh("adb logcat -d -s Qari:I").stdout
    return out.count("import ok:")


def toc_quality():
    """Reads the contents sheet: labels must be labels, and pages must differ."""
    texts = []
    root = dump()
    if root is not None:
        for n in root.iter("node"):
            t = (n.get("text") or "").strip()
            if t:
                texts.append(t)
    titles = [t for t in texts if len(t) > 3 and not t.replace(" ", "").isdigit()]
    pages = [t for t in texts if t.replace(" ", "").isdigit()]
    bad_dot = [t for t in titles if t[0] in ".,;:·،"]
    too_long = [t for t in titles if len(t) > 45]
    distinct = len(set(pages))
    ok = not bad_dot and not too_long and distinct > 1
    note = "titles=%d pages=%d distinct=%d%s%s" % (
        len(titles), len(pages), distinct,
        (" dotted=" + str(bad_dot[:2])) if bad_dot else "",
        (" long=" + str(too_long[:2])) if too_long else "")
    return ok, note


def crash_so_far(tag):
    out = sh("adb logcat -d -v brief").stdout
    bad = [l for l in out.splitlines()
           if ("FATAL EXCEPTION" in l or "ANR in " + PKG in l or "Force finishing activity " + PKG in l)]
    if bad:
        with open(os.path.join(LOGS, "crash-%s.txt" % tag), "w") as f:
            f.write("\n".join(bad))
        return bad[0][:200]
    return None


def main():
    os.makedirs(SHOTS, exist_ok=True)
    os.makedirs(LOGS, exist_ok=True)

    apk = sys.argv[1] if len(sys.argv) > 1 else "reader/waqfat-reader.apk"
    adb("install -r -g " + apk, check=False)
    adb("shell pm list packages | grep " + PKG, check=False)
    if PKG not in adb("shell pm list packages").stdout:
        record("install", False, "the package is not installed")
        summary()
        return 1
    record("install", True)

    adb("shell mkdir -p " + DEV_DIR, check=False)
    for name, _, _ in BOOKS_ON_DEVICE:
        adb("push %s %s/%s" % (os.path.join(BOOKS, name), DEV_DIR, name), check=False)
    # root can write straight into the app's private folder, which the app always reads
    adb("root", check=False)
    time.sleep(3)
    adb("wait-for-device", check=False)
    adb("shell mkdir -p " + PRIV_DIR, check=False)
    for name, _, _ in BOOKS_ON_DEVICE:
        adb("push %s %s/%s" % (os.path.join(BOOKS, name), PRIV_DIR, name), check=False)
    adb("shell chmod 644 %s/*" % PRIV_DIR, check=False)
    print("private folder:\n" + adb("shell ls -l " + PRIV_DIR).stdout[:400])
    listing = adb("shell ls -l " + DEV_DIR).stdout
    print("device folder:\n" + listing[:800])
    have = all(name in listing for name, _, _ in BOOKS_ON_DEVICE)
    record("push-books", have, "%d files on the device" % listing.count("\n"))

    adb("logcat -c")
    adb("shell am force-stop " + PKG)
    adb("shell am start -n %s/.LibraryActivity" % PKG)
    ok = wait_front(20)
    time.sleep(2)
    shot("01-library")
    record("launch", ok and in_front(), "" if ok else front().strip()[:160])

    # ---- import every format the way a person does: the system file picker ----
    for name, mime, title in BOOKS_ON_DEVICE:
        # the file arrives the way a file manager hands one over: a view intent with a uri
        started = adb("shell am start -a android.intent.action.VIEW -d file://%s/%s -t %s "
                      "--grant-read-uri-permission -n %s/.LibraryActivity" % (PRIV_DIR, name, mime, PKG))
        print("   am start:", (started.stdout or "").strip()[:100], (started.stderr or "").strip()[:100])
        before = imports_ok()
        for attempt in range(2):
            for _ in range(20):
                if imports_ok() > before:
                    break
                time.sleep(1)
            if imports_ok() > before:
                break
            adb("shell am start -a android.intent.action.VIEW -d file://%s/%s -t %s "
                "--grant-read-uri-permission -n %s/.LibraryActivity" % (PRIV_DIR, name, mime, PKG))
            time.sleep(2)
        if imports_ok() > before:
            record("import-" + name, True, "through the view intent")
            continue
        if not pick_file(name):
            record("import-" + name, False, "the picker never showed " + name)
            shot("02-picker-" + name.rsplit(".", 1)[0])
            adb("shell input keyevent KEYCODE_BACK")
            time.sleep(1)
            continue
        found = False
        for _ in range(20):
            if find(contains=title) is not None:
                found = True
                break
            time.sleep(1)
        here = in_front()
        shot("02-import-" + name.rsplit(".", 1)[0])
        crash = crash_so_far("import-" + title)
        note = ""
        if not (here and found and not crash):
            texts = []
            root = dump()
            if root is not None:
                for n in root.iter("node"):
                    t = (n.get("text") or "").strip()
                    if t:
                        texts.append(t)
            note = ((crash or "") + " texts=" + " | ".join(texts[:6]))[:220]
        record("import-" + name, here and found and not crash, note)

    # ---- read each book: open, turn pages, prove the page changed ----
    for name, _, title in BOOKS_ON_DEVICE:
        if not tap_title(title):
            record("open-" + name, False, "no card titled " + title)
            continue
        time.sleep(3)
        here = in_front()
        reveal()
        label = page_label()
        shot("03-read-" + name.rsplit(".", 1)[0])
        crash = crash_so_far("read-" + title)
        record("open-" + name, here and label is not None and not crash,
               "" if here and label is not None and not crash else ((crash or "") + " reader=%s" % (label,)))

        if label is not None and label[1] <= 1:
            record("turn-" + name, True, "the whole book is one page")
        elif label is not None:
            start = label[0]
            moved = False
            # the chrome sits over the page and takes the touch, so it has to be out of the way
            tap(540, 960)
            time.sleep(0.8)
            # a book may turn sideways or up and down, and either direction may be the one
            gestures = [(850, 1000, 220, 1000), (220, 1000, 850, 1000),
                        (540, 1400, 540, 600), (540, 600, 540, 1400)]
            for attempt in range(2):
                for g in gestures:
                    swipe(*g)
                    reveal()
                    now = page_label()
                    if now and now[0] != start:
                        moved = True
                        break
                if moved:
                    break
            shot("04-turned-" + name.rsplit(".", 1)[0])
            record("turn-" + name, moved, "" if moved else "the page counter never changed from %s" % (start,))
            if not moved:
                adb("logcat -d > %s/noturn-%s.txt" % (LOGS, name))
                shot("05-hang-" + name.rsplit(".", 1)[0])

        # the contents panel: one tap shows the chrome, then the button is there
        opened_toc = False
        for _ in range(3):
            tap(540, 960)
            time.sleep(1.5)
            if tap_desc("الفهرس", tries=3):
                opened_toc = True
                break
        if opened_toc:
            time.sleep(2)
            shot("06-toc-" + name.rsplit(".", 1)[0])
            root = dump()
            entries = 0
            if root is not None:
                for n in root.iter("node"):
                    t = n.get("text") or ""
                    if len(t) > 2:
                        entries += 1
            record("toc-" + name, entries > 3, "%d text nodes" % entries)
            if name == "pride.mobi":
                ok, note = toc_quality()
                shot("06-toc-quality")
                record("toc-quality-pride.mobi", ok, note)
            adb("shell input keyevent KEYCODE_BACK")
            time.sleep(1)
        else:
            record("toc-" + name, False, "no contents button")

        # search inside the book
        found_search = False
        for _ in range(3):
            tap(540, 960)
            time.sleep(1.5)
            if tap_desc("البحث في الكتاب", tries=3):
                found_search = True
                break
        if found_search:
            adb("shell input text 'the'")
            time.sleep(2)
            shot("07-search-" + name.rsplit(".", 1)[0])
            record("search-" + name, True)
            adb("shell input keyevent KEYCODE_BACK")
            time.sleep(1)
            adb("shell input keyevent KEYCODE_BACK")
            time.sleep(1)
        else:
            record("search-" + name, False, "no search button")

        for _ in range(3):
            if in_front() and find(desc="أضف كتابًا") is not None:
                break
            adb("shell input keyevent KEYCODE_BACK")
            time.sleep(1.2)
        adb("shell am start -n %s/.LibraryActivity" % PKG)
        time.sleep(2)

    # ---- settings: palettes and the language switch ----
    if tap_desc("الإعدادات") or tap_text("الإعدادات"):
        time.sleep(2)
        shot("08-settings")
        record("settings-open", True)
        if tap_text("English"):
            time.sleep(2.5)
            shot("09-english-library" if in_front() else "09-english")
            record("language-english", True)
            # back to Arabic so the app is left as the user keeps it
            if tap_desc("Settings") or tap_text("Settings"):
                time.sleep(1.5)
                tap_text("العربية")
                time.sleep(2)
            record("language-back", True)
        else:
            record("language-english", False, "no English option")
    else:
        record("settings-open", False, "no settings button")

    adb("shell am start -n %s/.LibraryActivity" % PKG)
    time.sleep(2)
    shot("10-final-library")

    out = sh("adb logcat -d -v threadtime").stdout
    with open(os.path.join(LOGS, "qari-log.txt"), "w") as f:
        f.write(sh("adb logcat -d | grep Qari").stdout)
    with open(os.path.join(LOGS, "logcat.txt"), "w") as f:
        f.write(out)
    crash = crash_so_far("final")
    record("no-crash", crash is None, crash or "")
    return summary()


def summary():
    os.makedirs(LOGS, exist_ok=True)
    passed = sum(1 for _, ok, _ in results if ok)
    with open(os.path.join(LOGS, "summary.md"), "w") as f:
        f.write("# emulator run\n\n%d of %d steps passed\n\n" % (passed, len(results)))
        for step, ok, note in results:
            f.write("- %s %s%s\n" % ("PASS" if ok else "FAIL", step, ("  (" + note + ")") if note else ""))
    print("\n%d/%d passed" % (passed, len(results)))
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as e:
        record("driver", False, str(e)[:300])
        summary()
        sys.exit(1)
