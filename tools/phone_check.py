#!/usr/bin/env python3
"""Uses the app on a real phone or an emulator the way a person does, and keeps a picture of every step.

    python3 tools/phone_check.py resolve-preview.apk --out pictures

It wipes the preview app first, then goes through the first start, the tips, adding an item, signing the day, a call with
the screen off, the timer, the streak, a routine, the camera, the microphone, the full alarm over the lock screen, the same
with battery use set to Restricted, a restart, and on an emulator the midnight between two years. With --alarms it only does
what decides whether it rings. It fails when something is missing or crashes. The preview app is separate from the real one,
so nothing of yours is touched.

An emulator gets a PIN on its lock screen, so the full alarm has to come over a real lock. After the restart a must has to
call and then ring in full before anyone has unlocked the phone, and be started from there. On your own phone, set the
screen lock to "Swipe" or "None" while it runs. The whole check takes about twenty minutes.
"""
import argparse
import collections
import datetime as dt
import pathlib
import re
import struct
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "com.novapixelstudios.resolve.preview"
PIN = "2580"
MAIN = f"{APP}/com.novapixelstudios.resolve.MainActivity"


class Failed(Exception):
    pass


def adb(*args, timeout=60, binary=False):
    try:
        done = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        raise Failed(f"The phone stopped answering: adb {' '.join(args)[:120]}") from None
    return done.stdout if binary else (done.stdout + done.stderr).decode("utf-8", "replace")


def sh(command, **how):
    return adb("shell", command, **how)


def started(calm=15):
    """Waits until the phone is up, and has calmed down a little."""
    adb("wait-for-device", timeout=300)
    for _ in range(150):
        if sh("getprop sys.boot_completed").strip() == "1" and "package:" in sh("pm path android") and "RUNNING_" in sh("dumpsys user"):
            break
        time.sleep(2)
    time.sleep(calm)


def locked_storage():
    """True after a restart, until the PIN was given for the first time."""
    return "RUNNING_LOCKED" in sh("dumpsys user")


class Phone:
    def __init__(self, out, size=None):
        self.out = pathlib.Path(out)
        self.out.mkdir(parents=True, exist_ok=True)
        self.size = size
        self.fit()
        size = re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]
        self.w, self.h = int(size[0]), int(size[1])
        self.dp = int(re.findall(r"(\d+)", sh("wm density"))[-1]) / 160
        self.sdk = int(sh("getprop ro.build.version.sdk"))
        self.emulator = "1" in sh("getprop ro.boot.qemu") + sh("getprop ro.kernel.qemu")
        self.pin = False
        self.zone = None
        if self.emulator:
            # It is slow without a graphics card, and Android would ask whether to close the launcher.
            sh("settings put global hide_error_dialogs 1")
        self.count = 0

    def fit(self):
        """Makes the screen smaller, so an emulator without a graphics card can keep up. Android 11 forgets this in a restart."""
        if self.size:
            wide, high, dots = self.size.split("x")
            sh(f"wm size {wide}x{high}")
            sh(f"wm density {dots}")
            time.sleep(4)

    # ---- eyes

    def shot(self, name):
        self.count += 1
        to = self.out / f"{self.count:02d}-{name}.png"
        picture = adb("exec-out", "screencap", "-p", binary=True)
        if picture.startswith(b"\x89PNG"):
            to.write_bytes(picture)
        elif self.emulator:
            # An emulator without a graphics card can not always take its own picture. Then it is taken from outside.
            adb("emu", "screenrecord", "screenshot", str(self.out.resolve()))
            for made in sorted(self.out.glob("Screenshot*.png")):
                made.replace(to)

    def nodes(self):
        """What a screen reader would find. Empty while something on the screen keeps moving."""
        said = sh("uiautomator dump /sdcard/ui.xml")
        if "dumped" not in said:
            return []
        try:
            tree = ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml"))
        except ET.ParseError:
            return []
        found = []
        for node in tree.iter("node"):
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds")))
            if x2 > x1 and y2 > y1:
                found.append((node.get("text") or "", node.get("content-desc") or "", (x1, y1, x2, y2)))
        return found

    def white_button(self):
        """How far down the white button is, or None. A line of pixels near its left end is white from its top to its bottom."""
        raw = adb("exec-out", "screencap", binary=True)
        wide, high = struct.unpack("<II", raw[:8]) if len(raw) > 16 else (0, 0)
        first = len(raw) - wide * high * 4
        best = (0, 0)
        if wide and first in (12, 16):
            line = [min(raw[first + (y * wide + int(wide * .16)) * 4:][:3]) > 220 for y in range(high)]
            top = None
            for y, white in enumerate(line + [False]):
                if white and top is None:
                    top = y
                elif not white and top is not None:
                    best, top = max(best, (y - top, (y + top) / 2)), None
        return best[1] * self.h / high if best[0] > 30 * self.dp else None

    def look(self, words, last=False):
        """Finds something by exactly these words, or else by words that hold them."""
        # Android sees nothing while something moves. One empty look proves nothing, so it looks again.
        nodes = self.nodes() or self.nodes() or self.nodes()
        if any("isn't responding" in n[0] and "Preview" not in n[0] and "RESOLVE" not in n[0] for n in nodes):
            # The launcher of a slow emulator, not this app. Without a tap, its question stays on top of everything.
            for text, _, (x1, y1, x2, y2) in nodes:
                if text == "Wait":
                    self.tap_at((x1 + x2) / 2, (y1 + y2) / 2)
                    time.sleep(2)
            return None
        hits = [n for n in nodes if words in n[:2]] or [n for n in nodes if words in n[0] or words in n[1]]
        return hits[-1 if last else 0] if hits else None

    def see(self, words, wait=30, last=False):
        end = time.time() + wait
        while time.time() < end:
            hit = self.look(words, last)
            if hit:
                return hit
            time.sleep(0.5)
        raise Failed(f"“{words}” never showed up. On the screen: {[n[0] or n[1] for n in self.nodes() if n[0] or n[1]][:25]}")

    def any_of(self, *words, wait=30):
        """The first of these that is on the screen."""
        end = time.time() + wait
        while time.time() < end:
            there = [t for n in self.nodes() for t in n[:2]]
            for w in words:
                if any(w in t for t in there):
                    return w
            time.sleep(0.5)
        raise Failed(f"None of {words} showed up")

    # ---- hands

    def tap_at(self, x, y):
        sh(f"input tap {int(x)} {int(y)}")

    def tap(self, words, wait=30, last=False):
        x1, y1, x2, y2 = self.see(words, wait, last)[2]
        if (y1 + y2) / 2 < 48 * self.dp:
            # The page is scrolled, and this lies behind the bar of the system, which would take the tap.
            sh(f"input swipe {self.w // 2} {int(self.h * .4)} {self.w // 2} {int(self.h * .75)} 300")
            time.sleep(1.5)
            x1, y1, x2, y2 = self.see(words, wait, last)[2]
        self.tap_at((x1 + x2) / 2, (y1 + y2) / 2)
        time.sleep(0.8)

    def past_tip(self, title, after, picture=None, wait=60):
        """
        Closes the tip that a page shows the first time, and comes back when [after] can be seen without it. A tip waits a
        second before it shows, and on a slow phone a tap can come too early, so this looks until it is really gone.
        """
        start, came = time.time(), False
        while time.time() < start + wait:
            if self.any_of(title, after) == title:
                if picture and not came:
                    self.shot(picture)
                came = True
                self.tap("Got it")
            elif came:
                return
            elif time.time() > start + 20:
                raise Failed(f"The tip “{title}” never came")
            else:
                time.sleep(1)
        raise Failed(f"The tip “{title}” did not close")

    def drawn(self, what):
        """
        Says how many pictures the app drew since the last time, and how long half of them took at the most. An emulator
        without a graphics card is slow, so this is only good for comparing one version of the app with another.
        """
        said = sh(f"dumpsys gfxinfo {APP}")
        count = re.search(r"Total frames rendered: (\d+)", said)
        half = re.search(r"50th percentile: (\d+)ms", said)
        if count and half and what:
            print(f"   {what}: {count[1]} pictures, {half[1]} ms each")
        sh(f"dumpsys gfxinfo {APP} reset")
        return int(count[1]) if count else 0

    def restless(self):
        """Says what keeps moving on this page. Android shows nothing of a page that never rests, and this helps to find out why."""
        self.drawn(None)
        said = sh("timeout 6 uiautomator events", timeout=30)
        self.drawn("six seconds of this page")
        events = re.findall(r"EventType: (\w+).*?PackageName: ([\w.]+).*?ClassName: ([\w.$]+)", said)
        for event, times in collections.Counter(events).most_common(5):
            print("  ", times, "x", *event)

    def freeze(self):
        """
        Android 10 gives up on a window that waited half a second for room to draw, and it stays frozen. This holds the part of
        Android that puts the screen together for a moment, again and again, until that happens. The app has to notice it, and
        come back by itself.
        """
        def gave_up():
            return sh("logcat -d -b main -s OpenGLRenderer:W").count("reserveNext failed, error = -2147483648")
        before = gave_up()
        adb("root")
        time.sleep(3)
        adb("wait-for-device", timeout=120)
        for _ in range(12):
            sh("one=$(pidof surfaceflinger); for i in 1 2 3 4; do kill -STOP $one; sleep 0.9; kill -CONT $one; sleep 0.3; done")
            if gave_up() > before:
                break
        else:
            raise Failed("Android 10 did not give up on this window, so nothing is known about what the app does then")
        time.sleep(5)
        self.drawn(None)
        time.sleep(5)
        print(f"   Android gave up on this window, and the app asked for a new surface {sh('logcat -d -b main -s RESOLVE:W').count('new surface')} x")
        if not self.drawn("five seconds after that"):
            raise Failed("Android gave up on the window, and nothing on it moves any more")
        self.shot("back-again")
        adb("unroot")
        time.sleep(3)
        adb("wait-for-device", timeout=120)

    def pull(self, label, picture=None, after=0.8):
        """Pulls the glass up from the bottom, and again when a slow phone missed it."""
        x = self.w // 2
        for _ in range(4):
            sh(f"input swipe {x} {int(self.h - 90 * self.dp)} {x} {int(self.h * .34)} 700")
            time.sleep(after)
            if picture:
                self.shot(picture)
            if not self.look(label):
                return
        raise Failed(f"The glass did not let go of “{label}”")

    def type(self, words):
        """Types, and waits until all of it has arrived. A slow phone drops letters, so what is missing is typed again."""
        there = ""
        for _ in range(6):
            sh("input text '" + words[len(there):].replace(" ", "%s") + "'")
            seen = False
            for _ in range(4):
                time.sleep(1)
                nodes = self.nodes()
                seen = seen or bool(nodes)
                starts = [n[0] for n in nodes if n[0] and words.startswith(n[0]) and len(n[0]) > 3]
                there = max(starts, key=len, default="")
                if there == words:
                    return
            if not seen and self.sdk == 28:
                # To Android 9, a cursor that blinks is a page that changes, so it shows nothing of it. What follows tells enough.
                return
            if not seen:
                raise Failed(f"“{words}” was typed, but something on the page never rests, so nothing can be seen of it")
        raise Failed(f"Only “{there}” arrived of “{words}”")

    def add(self):
        """Adds what was typed. Android 9 shows nothing of a page with a cursor, so there the button is found in the picture."""
        if self.sdk != 28:
            return self.tap("Add to today")
        self.put_keyboard_away()
        self.tap_at(self.w / 2, self.white_button() or self.h * .9)
        time.sleep(0.8)

    def key(self, code):
        sh(f"input keyevent {code}")

    def put_keyboard_away(self):
        """Back closes the keyboard when there is one, and the page when there is none."""
        if "mInputShown=true" in sh("dumpsys input_method"):
            self.key(4)
            time.sleep(1.5)

    def scroll_to(self, words):
        for _ in range(6):
            hit = self.look(words)
            # The big button at the bottom lies over the last rows.
            if hit and hit[2][3] < self.h * .86:
                return hit
            sh(f"input swipe {self.w // 2} {int(self.h * .62)} {self.w // 2} {int(self.h * .36)} 400")
            time.sleep(1)
        raise Failed(f"“{words}” is not on this page")

    def hold(self, words, seconds):
        x1, y1, x2, y2 = self.see(words)[2]
        x, y = (x1 + x2) // 2, (y1 + y2) // 2
        sh(f"input swipe {x} {y} {x} {y} {int(seconds * 1000)}")
        time.sleep(1)

    def clock(self):
        return dt.datetime.strptime(sh("date +%Y-%m-%dT%H:%M:%S").strip(), "%Y-%m-%dT%H:%M:%S")

    def late_morning(self):
        """
        Takes an emulator to a time zone where it is late in the morning. RESOLVE makes no sound at night, and this runs at any
        hour. After a restart, Android 9 moves the clock by the hours of its time zone, so the clock may have to be set as well.
        """
        def good():
            return 8 <= self.clock().hour < 17
        if not self.emulator or good():
            return
        # The signs of these zones are the wrong way round: Etc/GMT+9 is nine hours behind. It stays the one it was at first.
        self.zone = zone = self.zone or f"Etc/GMT{dt.datetime.now(dt.timezone.utc).hour - 11:+d}"
        sh("settings put global auto_time_zone 0")
        # Android 8 only lets root do this.
        for command, root in (
            (f"cmd alarm set-timezone {zone}", False),
            ("cmd alarm set-time {now}000", False),
            (f"setprop persist.sys.timezone {zone}; am broadcast -a android.intent.action.TIMEZONE_CHANGED --es time-zone {zone}", True),
            ("date @{now}; am broadcast -a android.intent.action.TIME_SET", True),
        ):
            if root:
                adb("root")
                time.sleep(3)
                adb("wait-for-device", timeout=120)
            sh(command.replace("{now}", f"{time.time():.0f}"))
            time.sleep(3)
            if good():
                return

    def set_clock(self, moment):
        """Sets the clock of an emulator. False when this Android does not let that be done from here."""
        seconds = int((moment - dt.datetime(1970, 1, 1)).total_seconds() - int(sh("date +%z").strip()[:3]) * 3600)
        sh("settings put global auto_time 0")
        for way in ("alarm", "root"):
            if way == "alarm":
                sh(f"cmd alarm set-time {seconds * 1000}")
            else:
                adb("root")
                time.sleep(3)
                adb("wait-for-device", timeout=120)
                sh(f"date @{seconds}")
                sh("am broadcast -a android.intent.action.TIME_SET")
            time.sleep(3)
            if abs((self.clock() - moment).total_seconds()) < 60:
                return True
        return False

    def wait_until(self, moment):
        """
        Waits for a time of the day. After a restart the clock of an emulator can jump, so that is looked after as well. The app
        sets its alarms again each time.
        """
        while True:
            now = self.clock()
            if self.emulator and not 8 <= now.hour < 17:
                self.late_morning()
            elif now >= moment:
                return
            time.sleep(1)

    def wake(self):
        self.key(224)
        time.sleep(1)

    def lock_with_pin(self):
        self.pin = self.emulator and "set to" in sh(f"locksettings set-pin {PIN}")
        print("   the lock screen has a PIN" if self.pin else "   the lock screen has no PIN")

    def take_pin_off(self):
        sh(f"locksettings clear --old {PIN}")
        self.pin = False

    def guarded(self):
        """True while the lock screen is there."""
        said = sh("dumpsys window") + sh("dumpsys activity activities")
        return bool(re.search(r"(mKeyguardShowing|mShowingLockscreen|isKeyguardShowing|mDreamingLockscreen|keyguardShowing|KeyguardShowing)=true", said))

    def unlock(self):
        self.wake()
        for _ in range(4):
            if not self.guarded():
                return
            sh("wm dismiss-keyguard")
            time.sleep(1.5)
            if self.pin and self.guarded():
                sh(f"input text {PIN}")
                self.key(66)
                time.sleep(2)
        if self.guarded():
            raise Failed("The phone could not be unlocked")

    def sleep_deeply(self):
        """Sends the phone into the sleep it has after hours on a table. Android refuses that when an alarm clock is near."""
        sh("dumpsys battery unplug")
        sh("dumpsys deviceidle enable all")
        sh("dumpsys deviceidle force-idle deep")
        sh(f"am make-uid-idle {APP}")
        return sh("dumpsys deviceidle get deep").strip()

    def sleep_normally(self):
        sh("dumpsys deviceidle unforce")
        sh("dumpsys battery reset")

    def sounds(self):
        """True while the app plays something, or when this phone does not say who plays what."""
        uid = re.search(r"(?:userId|appId)=(\d+)", sh(f"dumpsys package {APP}"))
        players = [line for line in sh("dumpsys audio").splitlines() if "u/pid:" in line and "state:" in line]
        return not players or any(f"u/pid:{uid[1]}/" in p and "state:started" in p for p in players)

    def restrict(self, on):
        """What the battery settings of Android call "Restricted"."""
        sh(f"cmd appops set {APP} RUN_ANY_IN_BACKGROUND {'ignore' if on else 'allow'}")
        sh(f"am set-standby-bucket {APP} {'restricted' if on else 'active'}")

    def front(self):
        lines = [l for l in sh("dumpsys activity activities").splitlines() if "ResumedActivity" in l]
        return " ".join(lines)

    def crashed(self):
        log = adb("logcat", "-b", "crash", "-d")
        if APP in log:
            return log
        # What the app caught itself is a mistake too.
        caught = adb("logcat", "-d", "-s", "RESOLVE:W").splitlines()
        return "\n".join(line for line in caught if not line.startswith("---"))


def ring_a_test(phone, picture):
    """From the alarm check: one real alarm, with the screen off and the phone locked."""
    for _ in range(4):
        if phone.look("Ring a test"):
            break
        sh(f"input swipe {phone.w // 2} {int(phone.h * .75)} {phone.w // 2} {int(phone.h * .3)} 300")
        time.sleep(0.6)
    phone.tap("Ring a test")
    phone.key(223)
    sh(f"am make-uid-idle {APP}")
    time.sleep(14)
    front = phone.front()
    held = "isForeground=true" in sh(f"dumpsys activity services {APP}")
    sounds = phone.sounds()
    phone.shot(picture)
    if "AlarmActivity" not in front:
        raise Failed(f"The alarm did not take over the screen: {front}")
    if not sounds:
        print("  ", *[line.strip() for line in sh("dumpsys audio").splitlines() if "u/pid:" in line], sep="\n   ")
        raise Failed("The alarm's page is there, but there is no sound")
    # Android 9 never lets a restricted app hold on to a service. The sound is there for as long as the page is.
    if not held and phone.sdk != 28:
        raise Failed("It rings, but Android may end the service that makes the sound")
    print("   it rings, and is over the lock screen" if phone.guarded() else "   it rings. The phone was not locked")
    if phone.emulator and phone.sdk >= 35:
        # The clock of the lock screen takes its time to leave on a slow emulator. A few seconds later it has to be gone.
        time.sleep(4)
        phone.shot(f"{picture}-later")
    phone.pull("Swipe up to stop", after=2)
    if "AlarmActivity" in phone.front():
        raise Failed("Pulling the glass up did not stop the test")
    phone.unlock()


def sign(phone):
    """The first day that is signed, with one thing on it."""
    phone.tap("Sign", last=True)
    phone.past_tip("Pull the glass up to sign", "One thing today", "tip-sign")
    phone.shot("sign-the-day")
    phone.drawn(None)
    phone.pull("Swipe up to sign", "signing")
    phone.drawn("the pull")
    phone.past_tip("One ring for the whole day", "One thing left", "tip-ring")
    phone.shot("today-signed")


def check(phone, apk, restart, pages):
    def step(name):
        print("·", name, flush=True)

    step("install")
    adb("uninstall", APP)
    for _ in range(3):
        said = adb("install", "-r", apk, timeout=300)
        if "Success" in said:
            break
        print("  ", said.strip())
        time.sleep(20)
    else:
        raise Failed(f"The app was not installed: {said}")
    adb("logcat", "-b", "crash", "-c")
    phone.unlock()

    step("first start")
    print("  ", " ".join(l.strip() for l in sh(f"am start -W -n {MAIN}").splitlines() if "Time" in l))
    phone.see("Swipe up to start", wait=60)
    phone.shot("welcome")
    phone.pull("Swipe up to start", "the-name-through-the-lens")
    time.sleep(5)
    phone.shot("tasks-float-out")
    if phone.emulator and phone.sdk == 29:
        phone.freeze()
    # The marbles never rest, so Android finds nothing here. The one white button is found in the picture, and where the phone
    # can not take one, by its place above the bar at the bottom.
    inset = 48 * phone.dp if "threebutton" in sh("cmd overlay list | grep '\\[x\\].*navbar'") else 24 * phone.dp
    for _ in range(4):
        phone.tap_at(phone.w / 2, phone.white_button() or phone.h - inset - (24 + 54 + 10 + 29) * phone.dp)
        time.sleep(1.5)
        if phone.look("Your name"):
            break
    phone.see("your day happen?")
    phone.tap("Wake-up alarm")
    phone.shot("set-up")
    phone.tap("Next")
    phone.see("Alarm check")
    phone.shot("alarm-check")
    if phone.look("Fix notifications"):
        # Newer phones ask everybody, so this is allowed the way a person does it.
        phone.tap("Fix notifications")
        phone.see("send you notifications")
        phone.shot("the-phone-asks")
        phone.tap("ALLOW" if phone.look("ALLOW") else "Allow")
        phone.see("All calls allowed")
    phone.tap(phone.any_of("Later", "Go to my day"))

    step("tips")
    for i in range(8):
        button = phone.any_of("Start my day", "Next")
        phone.shot(f"tip-{i + 1}")
        phone.tap(button)
        if button == "Start my day":
            break
    phone.see("Nothing signed")
    phone.shot("today-empty")

    if pages:
        a_day(phone, step)
    else:
        phone.lock_with_pin()

    step("the full alarm over the lock screen")
    phone.tap("Alarm check")
    phone.any_of("silence your alarms", "lets alarms through")
    ring_a_test(phone, "full-alarm")

    if phone.sdk >= 28:
        step("the same, with battery use set to Restricted")
        phone.restrict(True)
        sh(f"am start -W -n {MAIN}")
        ring_a_test(phone, "full-alarm-restricted")
        phone.restrict(False)

    step("the alarm log")
    sh(f"am start -W -n {MAIN}")
    phone.tap("Alarm log")
    phone.see("all within a minute")
    phone.shot("alarm-log")
    late = [n[0] for n in phone.nodes() if re.fullmatch(r"On time|\d[\w ]* late", n[0])]
    print("   how late the alarms were:", late)

    phone.key(4)
    phone.key(4)
    phone.see("Add something")
    if pages:
        a_look_around(phone, step)

    if restart:
        step("a restart, and a must that rings before the first unlock")
        phone.tap("Today")
        phone.tap("Add something")
        time.sleep(1.5)
        due = (phone.clock() + dt.timedelta(minutes=5 if pages else 7)).replace(second=0)
        phone.type(f"Stretch today {due:%H:%M} 10 min must")
        phone.shot("a-must")
        phone.add()
        phone.see("Stretch")
        if not pages:
            # Nothing rings on a day that is not signed.
            sign(phone)
        if phone.pin and sh("getprop ro.crypto.type").strip() != "file":
            # Old phones ask for the PIN before Android starts, and until then no app can do anything.
            phone.take_pin_off()
        adb("reboot")
        time.sleep(20)
        started(calm=5)
        phone.fit()
        locked = locked_storage()
        print("   nobody has unlocked the phone yet" if locked else "   this phone opens its storage by itself")
        # Android tells every app about the restart, one after the other, and that takes a while.
        up = time.time()
        while APP not in sh("dumpsys alarm"):
            if time.time() > up + 150:
                raise Failed("The alarms were not set again after a restart")
            time.sleep(2)
        print(f"   the alarms are set again, {time.time() - up:.0f} s after the phone was up")
        phone.wait_until(due + dt.timedelta(seconds=8))
        if "Stretch" not in sh("dumpsys notification --noredact"):
            raise Failed("The call after the restart did not come")
        phone.wake()
        phone.shot("the-call-after-a-restart")
        phone.key(223)
        phone.wait_until(due + dt.timedelta(minutes=6, seconds=6))
        front = phone.front()
        phone.shot("the-full-alarm-after-a-restart")
        if "AlarmActivity" not in front:
            raise Failed(f"The full alarm did not take over the screen after the restart: {front}")
        if locked and not locked_storage():
            raise Failed("The phone was unlocked in the meantime, so this proves nothing")
        phone.pull("Swipe up to start", "started-from-the-lock-screen", after=3)
        phone.unlock()
        time.sleep(5)
        sh(f"am start -W -n {MAIN}")
        phone.see("Stretch")
        phone.see("Focus")
        phone.shot("after-the-restart")
        # This time the phone started the app and not a person, and everything has to be there all the same.
        phone.see("Add something")
        phone.tap("Calendar")
        phone.see("Rest days")
        phone.tap("Today")

    if phone.emulator and pages:
        midnight(phone, step)
    if phone.emulator:
        wake_up(phone, step)


def a_day(phone, step):
    """What a day is made of: writing it down, signing it, a call, the timer, and every other page on the way."""
    step("add an item by typing a line")
    due = (phone.clock() + dt.timedelta(minutes=4)).replace(second=0)
    phone.tap("Add something")
    time.sleep(1.5)
    phone.type(f"Call landlord today {due:%H:%M} 15 min")
    phone.shot("new-item")
    phone.tap("Add to today")
    phone.see("Call landlord")

    step("sign the day")
    sign(phone)
    if APP not in sh("dumpsys alarm"):
        raise Failed("No alarm is set")

    step("a call with the screen off, on a phone that wants to sleep")
    phone.lock_with_pin()
    phone.key(223)
    state = phone.sleep_deeply()
    phone.wait_until(due + dt.timedelta(seconds=6))
    print("   it came out of deep sleep" if state == "IDLE" else "   with this alarm coming, Android stays out of deep sleep")
    if "Call landlord" not in sh("dumpsys notification --noredact"):
        raise Failed("The call did not come")
    phone.wake()
    phone.shot("the-call-on-the-lock-screen")
    phone.sleep_normally()
    phone.unlock()

    step("the timer")
    sh(f"am start -W -n {MAIN}")
    phone.past_tip("This one is due", "Start", "tip-call")
    phone.tap("Start")
    phone.past_tip("The ring is the time left", "min left")
    phone.shot("timer")
    phone.drawn(None)
    time.sleep(10)
    phone.drawn("ten seconds of the timer")
    phone.tap("Done")
    phone.see("Resolved")
    phone.see("1 day in a row")
    phone.shot("resolved")
    phone.key(4)

    step("the streak")
    phone.tap("Your streak")
    phone.see("1 day in a row")
    phone.see("Spare links")
    phone.shot("streak")
    phone.tap("Best")
    phone.see("6 days to go")
    phone.shot("milestones")
    phone.key(4)
    phone.tap("See how active you are")
    phone.see("1 active day")
    phone.shot("activity")
    phone.key(4)
    phone.key(4)

    step("a routine")
    phone.tap("Add something")
    time.sleep(1.5)
    phone.type("Morning today")
    phone.put_keyboard_away()
    phone.scroll_to("Parts")
    phone.tap("Parts")
    phone.see("One thing after another")
    time.sleep(1)
    sh("input text 'Water%s2'")
    phone.key(66)
    sh("input text 'Read%s3'")
    phone.see("Use them, 5 min")
    phone.shot("parts")
    phone.tap("Use them, 5 min")
    phone.tap("Add to today")
    phone.see("Morning")
    phone.tap("Start")
    phone.past_tip("One thing after another", "1 of 2", "tip-parts")
    phone.shot("the-first-part")
    if "Water" not in sh("dumpsys notification --noredact"):
        raise Failed("The notification does not say which part is on")
    phone.tap("Next: read")
    phone.see("2 of 2")
    phone.shot("the-last-part")
    phone.tap("Done")
    phone.see("Resolved")
    phone.key(4)

    step("alarms that want a code or a photo")
    sh(f"pm grant {APP} android.permission.CAMERA")
    phone.tap("Add something")
    time.sleep(1.5)
    phone.type("Run today")
    phone.put_keyboard_away()
    phone.tap("Relentless")
    phone.scroll_to("How it stops")
    phone.tap("How it stops")
    phone.tap("Scan a code")
    seen = phone.any_of("Point it at a code", "The camera does not open")
    time.sleep(3)
    phone.shot("your-code")
    print("   the camera opens" if seen != "The camera does not open" and not phone.look("The camera does not open") else "   this emulator has no camera that opens")
    phone.tap("Make one to print")
    phone.see("Send the picture")
    phone.shot("a-code-to-print")
    phone.key(4)
    phone.see("How it stops")
    phone.tap("Take a photo")
    phone.tap("Try it")
    phone.see("This is how it ends")
    time.sleep(3)
    phone.shot("a-photo-to-stop-it")
    if phone.look("Take the photo"):
        phone.tap("Take the photo")
    print("  ", phone.any_of("Kept. Now begin", "so a swipe will do", wait=60))
    phone.pull("Swipe up to end it", after=2)
    phone.see("How it stops")
    phone.tap("Done")
    phone.tap("Close")
    phone.see("Nothing left")

    step("why it matters, in your own voice")
    sh(f"pm grant {APP} android.permission.RECORD_AUDIO")
    phone.tap("Goals")
    phone.tap("Set your first goal")
    time.sleep(1.5)
    phone.type("Read more")
    phone.tap("How many")
    sh("input text 6")
    phone.tap("Of what")
    sh("input text books")
    time.sleep(1)
    phone.put_keyboard_away()
    phone.scroll_to("Six books by")
    phone.shot("a-goal")
    phone.tap("Set the goal")
    phone.scroll_to("Say why it matters")
    phone.tap("Say why it matters")
    phone.see("Hold the glass and talk")
    time.sleep(1.5)
    phone.hold("Record", 2.5)
    phone.see("You said why")
    phone.shot("you-said-why")
    phone.tap("Hear it")
    time.sleep(.6)
    phone.shot("hearing-it")
    phone.see("Hear it")
    phone.key(4)
    phone.key(4)
    phone.tap("Today")


def a_look_around(phone, step):
    step("the light theme and the year")
    phone.tap("Settings")
    phone.tap("Light")
    phone.shot("settings-light")
    phone.key(4)
    phone.see("Nothing left")
    phone.shot("today-light")
    phone.tap("Goals")
    phone.shot("the-year-light")


def midnight(phone, step):
    """Sets the clock to the last minute of the year, and is there when it ends."""
    year = phone.clock().year if phone.clock().month > 1 else phone.clock().year - 1
    if not phone.set_clock(dt.datetime(year, 12, 31, 23, 58, 20)):
        print("   this Android does not let its clock be set from here, so midnight is left out")
        return
    step("New Year's Eve, and midnight")
    phone.unlock()
    sh(f"am start -W -n {MAIN}")
    phone.see(f"The last day of {year}")
    phone.shot("the-last-day")
    phone.tap(f"The last day of {year}")
    time.sleep(4)
    # From here on something always moves, and then nothing can be found by its words.
    phone.shot("the-last-evening")
    phone.tap_at(phone.w / 2, phone.h - (48 + 20 + 29) * phone.dp if "threebutton" in sh("cmd overlay list | grep '\\[x\\].*navbar'") else phone.h - (24 + 20 + 29) * phone.dp)
    time.sleep(3)
    phone.shot("it-waits-for-midnight")
    while phone.clock() < dt.datetime(year + 1, 1, 1, 0, 0, 4):
        time.sleep(1)
    for _ in range(3):
        phone.pull("Pull up the sun", "the-sun-comes-up", after=2.5)
        time.sleep(8)
        if phone.look("First light"):
            break
    phone.see("First light")
    phone.shot("first-light")
    phone.tap("Open the year")
    phone.see(f"for {year + 1}")
    phone.shot("choose-the-year")


def wake_up(phone, step):
    """The next morning. The phone is locked, nobody has touched it, and RESOLVE is the only alarm on it."""
    morning = (phone.clock() + dt.timedelta(days=1)).replace(hour=6, minute=0, second=0)
    phone.key(3)
    phone.key(223)
    if not phone.set_clock(morning - dt.timedelta(seconds=40)):
        print("   this Android does not let its clock be set from here, so the wake-up alarm is left out")
        return
    step("the wake-up alarm")
    while phone.clock() < morning + dt.timedelta(seconds=10):
        time.sleep(1)
    front, sounds = phone.front(), phone.sounds()
    phone.shot("the-wake-up-alarm")
    if "AlarmActivity" not in front:
        raise Failed(f"The wake-up alarm did not take over the screen: {front}")
    if not sounds:
        raise Failed("The page of the wake-up alarm is there, but there is no sound")
    phone.pull("Swipe up to sign", after=2)
    if "RingService" in sh(f"dumpsys activity services {APP}"):
        raise Failed("Pulling the glass up did not stop the wake-up alarm")
    phone.unlock()
    print("   it rang, and stopped when it was answered")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("apk")
    parser.add_argument("--out", default="pictures")
    parser.add_argument("--size", help="use the phone at another size, such as 720x1600x280 (the last is the density)")
    parser.add_argument("--no-restart", action="store_true")
    parser.add_argument("--alarms", action="store_true", help="only what decides whether it rings, which takes ten minutes")
    options = parser.parse_args()
    sys.stdout.reconfigure(line_buffering=True)
    started()
    phone = Phone(options.out, options.size)
    phone.late_morning()
    print(f"{sh('getprop ro.product.model').strip()}, Android {sh('getprop ro.build.version.release').strip()}, {phone.w}x{phone.h}, {phone.clock():%H:%M} there")
    if not 7 <= phone.clock().hour < 20:
        sys.exit("RESOLVE is quiet at night, so its calls can only be checked between 07:00 and 20:00.")
    problem = None
    try:
        check(phone, options.apk, not options.no_restart, not options.alarms)
    except Failed as failed:
        problem = str(failed)
    try:
        if problem:
            phone.shot("where-it-stopped")
            phone.restless()
        crash = phone.crashed()
        (phone.out / "crashes.txt").write_text(adb("logcat", "-b", "crash", "-d"))
        (phone.out / "log.txt").write_text(adb("logcat", "-d", "-t", "6000", timeout=120))
        if crash:
            problem = f"The app crashed.\n{crash[:4000]}\n{problem or ''}"
    except Failed as failed:
        problem = f"{problem}\n{failed}"
    if problem:
        sys.exit(f"FAILED: {problem}")
    print("Everything worked.")


if __name__ == "__main__":
    main()
