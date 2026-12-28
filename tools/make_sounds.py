#!/usr/bin/env python3
"""
The eight sounds of RESOLVE.

Every sound is an arrangement of real recordings: a Steinway, rubbed wine
glasses, hand chimes, a bowed vibraphone, timpani, a bass drum, and the small
clicks a harpsichord makes when its keys come up. They come from the Versilian
Community Sample Library, which is CC0, so this script and what it makes can
sit in a public repo. Nothing is generated: the only thing added is reverb.

    python3 tools/make_sounds.py fetch     download the recordings it uses (once, about 200 MB)
    python3 tools/make_sounds.py build design/src/main/res/raw
    python3 tools/make_sounds.py build out call done      only these two

Needs numpy, scipy and ffmpeg.

There are only eight on purpose. Five are alerts, and three mark a moment that
comes once a day or once per item. Taps, sliders and pages stay silent.

The idea: the three calls are three chords of one phrase. The first hangs on
D sus, the second drops to B flat, the full alarm climbs to C and stops there.
That phrase only has one way home, D major, and D major is only played when
something is finished.
"""
import os, re, subprocess, sys, urllib.parse, urllib.request
import numpy as np
from scipy.signal import butter, fftconvolve, lfilter, resample_poly, sosfilt

SR = 48000
HERE = os.path.dirname(os.path.abspath(__file__))
REC = os.environ.get("RESOLVE_RECORDINGS", os.path.join(HERE, "recordings"))
COMMIT = "7f9e4b50cf48d03092cbcb8091c77bc67cd81409"
SOURCE = f"https://raw.githubusercontent.com/sgossner/VCSL/{COMMIT}/"

# ---------------------------------------------------------------- recordings
PIANO = "Chordophones/Zithers/Grand Piano, Steinway B/"
CHIME = "Idiophones/Struck Idiophones/Hand Chimes/"
GLASS = "Idiophones/Friction Idiophones/Wine Glasses/Sustains/Fast/"
BOWED = "Idiophones/Struck Idiophones/Vibraphone/Bowed/"
DRUM = "Membranophones/Struck Membranophones/Bass Drum 2/"
TIMP = "Membranophones/Struck Membranophones/Timpani 1/"
CYMB = "Idiophones/Struck Idiophones/Suspended Cymbal 1/"
HARP = "Chordophones/Zithers/Harpsichord, English/Releases/Normal/"
BRAKE = "Idiophones/Struck Idiophones/Brake Drum/"

# instrument -> {the note it sounds: file}. Some files are named an octave low.
INST = {
    "felt": {n: f"{PIANO}Sus/JHPiano_Sus_Close_{n}_vl2_rr1.wav" for n in
             "D2 E2 F#2 G#2 A#2 C3 D3 E3 F#3 G#3 A#3 C4 D4 E4 F#4 G#4 A#4 C5 D5 E5 F#5 G#5 A#5 C6 D6".split()},
    "firm": {n: f"{PIANO}Sus/JHPiano_Sus_Close_{n}_vl4_rr1.wav" for n in
             "D2 E2 F#2 G#2 A#2 C3 D3 E3 F#3 G#3 A#3 C4 D4 E4 F#4 G#4 A#4 C5 D5 E5 F#5 G#5 A#5 C6 D6".split()},
    "chime": {n: f"{CHIME}sus_{s}_r01_main.wav" for n, s in
              (("C4", "C3"), ("D4", "D3"), ("E4", "E3"), ("F#4", "F#3"), ("G#4", "G#3"), ("A#4", "A#3"), ("C5", "C4"),
               ("D5", "D4"), ("E5", "E4"), ("F#5", "F#4"), ("G#5", "G#4"), ("A5", "A4"), ("C6", "C5"), ("D6", "D5"),
               ("E6", "E5"), ("F#6", "F#5"))},
    "glass": {"D#5": f"{GLASS}glass1_D#4_Fast_1_main.wav", "F#5": f"{GLASS}glass2_F#4_Fast_1_Main.wav",
              "A#5": f"{GLASS}glass3_A#4_Fast_1_Main.wav", "D6": f"{GLASS}glass4_D5_Fast_1_Main.wav"},
    "bowed": {"E4": f"{BOWED}Vibes_bowed_E3_rr1_Main.wav", "G4": f"{BOWED}Vibes_bowed_G3_rr1_Main.wav",
              "D5": f"{BOWED}Vibes_bowed_D4_rr1_Main.wav", "A5": f"{BOWED}Vibes_bowed_A4_rr1_Main.wav"},
}
HITS = {
    "drum_pp": DRUM + "bassdrum_hit_pp1.wav", "drum_mp": DRUM + "bassdrum_hit_mp1.wav",
    "drum_mf": DRUM + "bassdrum_hit_mf1.wav", "drum_f": DRUM + "bassdrum_hit_f.wav",
    "timp": TIMP + "Hit/Timpani3_Hit_v4_rr1_Sum.wav", "timp2": TIMP + "Hit/Timpani3_Hit_v4_rr2_Sum.wav",
    "timp_soft": TIMP + "Hit/Timpani3_Hit_v3_rr1_Sum.wav", "timp_roll": TIMP + "Roll/Timpani3_Roll_v5_rr1_Sum.wav",
    "swell": CYMB + "susCymb1_cresc_2s.wav", "swell_long": CYMB + "susCymb1_cresc_4s.wav", "cymbal": CYMB + "susCymb1_hit_pp1.wav",
    "blade1": HARP + "ZuckermannKitHarpsi_Normal_Rel_A#3_rr1.wav", "blade2": HARP + "ZuckermannKitHarpsi_Normal_Rel_D3_rr1.wav",
    "blade3": HARP + "ZuckermannKitHarpsi_Normal_Rel_E5_rr1.wav", "blade4": HARP + "ZuckermannKitHarpsi_Normal_Rel_D5_rr1.wav",
    "key": PIANO + "Rel/JHPiano_NoSusRel_Close_D3_vl2_rr1.wav", "key_low": PIANO + "Rel/JHPiano_NoSusRel_Close_E1_vl2_rr1.wav",
    "steel": BRAKE + "BrakeDrum1_Hammer_v1_rr1_Mid.wav",
}
TIMP_HZ = 143.0                 # what that timpano is tuned to

_raw, _cents = {}, {}


def files():
    return sorted({p for g in INST.values() for p in g.values()} | set(HITS.values()))


def fetch():
    for p in files():
        to = os.path.join(REC, p)
        if os.path.exists(to):
            continue
        os.makedirs(os.path.dirname(to), exist_ok=True)
        print("getting", p)
        urllib.request.urlretrieve(SOURCE + urllib.parse.quote(p), to)


def raw(path):
    if path not in _raw:
        full = path if os.path.isabs(path) else os.path.join(REC, path)
        if not os.path.exists(full):
            sys.exit(f"missing recording: {path}\nrun: python3 make_sounds.py fetch")
        pcm = subprocess.run(["ffmpeg", "-v", "error", "-i", full, "-ac", "2", "-ar", str(SR), "-f", "f32le", "-"],
                             capture_output=True, check=True).stdout
        _raw[path] = np.frombuffer(pcm, np.float32).reshape(-1, 2).astype(np.float64)
    return _raw[path]


# ---------------------------------------------------------------- pitch
SEMI = dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)


def midi(n):
    m = re.fullmatch(r"([A-G])([#b]?)(\d)", n)
    return SEMI[m[1]] + {"#": 1, "b": -1, "": 0}[m[2]] + 12 * (int(m[3]) + 1)


def hz(n):
    return 440 * 2 ** ((midi(n) - 69) / 12)


def tuning(inst, name):
    """How many cents sharp the recorded note is. The piano is in tune; the glasses can be half a semitone out."""
    if inst in ("felt", "firm"):
        return 0.0
    k = (inst, name)
    if k not in _cents:
        x = raw(INST[inst][name]).mean(1)
        a = int((3 if inst in ("glass", "bowed") else .2) * SR)
        s = x[a:a + int((4 if inst in ("glass", "bowed") else 1.2) * SR)]
        n, f = 1 << 19, hz(name)
        X = np.abs(np.fft.rfft(s * np.hanning(len(s)), n))
        best = 0
        for h in (1, 2):
            lo, hi = (int(f * h * 2 ** (c / 1200) * n / SR) for c in (-85, 85))
            i = lo + int(np.argmax(X[lo:hi]))
            if X[i] > best:
                best = X[i]
                a_, b_, c_ = np.log(X[i - 1:i + 2] + 1e-15)
                _cents[k] = 1200 * np.log2((i + .5 * (a_ - c_) / (a_ - 2 * b_ + c_)) * SR / n / h / f)
    return _cents[k]


def respeed(x, rate, n):
    """Plays x back at a changing speed. rate is one number or one per output sample."""
    pos = np.cumsum(np.broadcast_to(np.asarray(rate, float), (n,)))
    need = int(min(len(x), pos[-1] + 64))
    y = resample_poly(np.vstack([x[:need], np.zeros((64, 2))]), 4, 1, axis=0)
    g = pos * 4
    return np.stack([np.interp(g, np.arange(len(y)), y[:, c], right=0) for c in (0, 1)], 1)


# ---------------------------------------------------------------- shaping
def db(g):
    return 10 ** (g / 20)


def cut(x, lo=None, hi=None, order=2):
    if lo:
        x = sosfilt(butter(order, lo, "high", fs=SR, output="sos"), x, axis=0)
    if hi:
        x = sosfilt(butter(order, hi, "low", fs=SR, output="sos"), x, axis=0)
    return x


def timp_to(name):
    """Semitones that bring the timpano to a note."""
    return 12 * np.log2(hz(name) / TIMP_HZ)


def shape(x, attack, release):
    n, a, r = len(x), max(2, int(attack * SR)), max(2, int(release * SR))
    e = np.ones(n)
    a, r = min(a, n), min(r, n)
    e[:a] *= .5 - .5 * np.cos(np.pi * np.arange(a) / a)
    e[-r:] *= (.5 + .5 * np.cos(np.pi * np.arange(r) / r)) ** 1.6
    return x * e[:, None]


def k_weight(x):
    y = lfilter([1.53512485958697, -2.69169618940638, 1.19839281085285], [1, -1.69065929318241, .73248077421585], x, axis=0)
    return lfilter([1, -2, 1], [1, -1.99004745483398, .99007225036621], y, axis=0)


def loudness(x, win=.4):
    """Loudest moment, in LUFS (BS.1770 weighting, 400 ms window)."""
    n = int(win * SR)
    p = (k_weight(np.vstack([x, np.zeros((n, 2))])) ** 2).sum(1)
    c = np.concatenate([[0], np.cumsum(p)])
    return -0.691 + 10 * np.log10(((c[n:] - c[:-n])[::240] / n).max() + 1e-12)


def level(x, target=-20.0, win=.4):
    return x * db(target - loudness(x, win))


# ---------------------------------------------------------------- players
def note(inst, name, dur, g=0.0, attack=None, release=None, hi=None, bend=None, start=None, pan=0.0):
    """One recorded note, put in tune. bend: (cents at the start, seconds to arrive)."""
    names = INST[inst]
    near = min(names, key=lambda k: (abs(midi(k) - midi(name)), k))
    x = raw(names[near])
    held = inst in ("glass", "bowed")
    if held:
        x = x[int((start if start is not None else (3.0 if inst == "glass" else .5)) * SR):]
    else:
        m = np.abs(x).max(1)
        x = x[max(0, int(np.argmax(m > m.max() * .05)) - 24):]
    rate = 2 ** ((midi(name) - midi(near)) / 12 - tuning(inst, near) / 1200)
    n = int(dur * SR)
    if bend:
        t = np.arange(n) / SR
        k = np.clip(t / bend[1], 0, 1)
        rate = rate * 2 ** (bend[0] * (1 - k * k * (3 - 2 * k)) / 1200)
    y = respeed(x, rate, n)
    if held:
        y = cut(y, hz(name) * .75, min(9000, hz(name) * 8))
    else:
        y = cut(y, hz(name) * .62, None, 3)              # the room under the note, not the note
    if hi:
        y = cut(y, None, hi, 1)
    y = shape(y, attack if attack is not None else (.12 if held else .0015), release if release is not None else min(.6, dur * .5))
    y = level(y) * db(g)
    if pan:
        y = y * np.array([np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)]) * 2 ** .5
    return y


def hit(name, dur, g=0.0, lo=None, hi=None, semis=0.0, release=None, attack=.0008, at=None, by_peak=False, pan=0.0):
    """One recorded hit, click or swell. at: seconds into the recording."""
    x = raw(HITS.get(name, name))
    m = np.abs(x).max(1)
    a = int(at * SR) if at is not None else max(0, int(np.argmax(m > m.max() * .08)) - 20)
    y = respeed(x[a:], 2 ** (semis / 12), int(dur * SR))
    y = cut(y, lo, hi)
    y = shape(y, attack, release if release is not None else dur * .7)
    y = y / (np.abs(y).max() + 1e-9) * .35 if by_peak else level(y)
    if pan:
        y = y * np.array([np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)]) * 2 ** .5
    return y * db(g)


class Mix:
    def __init__(self, dur):
        self.x = np.zeros((int(dur * SR), 2))
        self.wet = np.zeros_like(self.x)

    def add(self, at, y, wet=0.25):
        a = int(round(at * SR))
        n = min(len(y), len(self.x) - a)
        if n > 0:
            self.x[a:a + n] += y[:n]
            self.wet[a:a + n] += y[:n] * wet
        return self

    def chord(self, at, inst, notes, dur, g=0.0, roll=.018, wet=.25, **kw):
        """notes: 'D3 A3 F#4' or [('D3', -4), ...]. Rolled from the bottom, like a hand."""
        for i, n in enumerate(notes.split() if isinstance(notes, str) else notes):
            name, ng = (n, 0) if isinstance(n, str) else n
            self.add(at + i * roll, note(inst, name, dur, g + ng, pan=np.clip((midi(name) - 66) / 40, -.35, .35), **kw), wet)
        return self

    def hush(self, at, dur, depth=-22):
        """The short silence before a landing."""
        t = np.arange(len(self.x)) / SR
        d = np.clip(np.minimum((t - at) / .03, (at + dur - t) / .012), 0, 1)
        e = db(depth * d)[:, None]
        self.x *= e
        self.wet *= e
        return self

    def out(self, room=1.6, wet_db=-9.0, pre=.016):
        ir = space(room)
        w = np.stack([fftconvolve(self.wet[:, c], ir[:, c]) for c in (0, 1)], 1)
        p = int(pre * SR)
        w = np.vstack([np.zeros((p, 2)), w])[:len(self.x)]
        return self.x + w * db(wet_db)


def space(t60, seed=7):
    """A plain reverb: decaying noise, darker as it fades. The room, not a sound."""
    r = np.random.default_rng(seed)
    n = int(t60 * 1.15 * SR)
    t = np.arange(n) / SR
    out = np.zeros((n, 2))
    for lo, hi, k, g in ((160, 700, 1.0, 1.0), (700, 2600, .85, .9), (2600, 7500, .45, .55)):
        out += cut(r.standard_normal((n, 2)), lo, hi) * (10 ** (-3 * t / (t60 * k)))[:, None] * g
    out *= np.minimum(1, t / .012)[:, None]
    return out / np.sqrt((out ** 2).sum(0))


# ---------------------------------------------------------------- the lens: clicks


def blade(i=0, g=0.0):
    """One blade of the lens. Four takes, so it never repeats itself."""
    return hit(f"blade{i % 4 + 1}", .07, g, lo=500, hi=9000, semis=(3, 5, 2, 4)[i % 4], release=.045, by_peak=True)


def latch(g=0.0, deep=True):
    """The lens locks: a key coming up, a touch of steel, and something soft behind it."""
    m = np.zeros((int(.32 * SR), 2))
    def put(at, y):
        a = int(at * SR)
        m[a:a + len(y)] += y[:len(m) - a]
    put(0, hit("blade2", .08, -1, lo=350, hi=8000, release=.05, by_peak=True))
    put(.0, hit("steel", .09, -11, lo=300, hi=4200, semis=-4, release=.075, by_peak=True))
    put(.026, hit("blade4", .07, -5, lo=500, hi=9000, semis=2, release=.045, by_peak=True))
    if deep:
        put(0, hit("key_low", .22, -4, lo=60, hi=900, release=.16, by_peak=True))
    return m * db(g)


def glasses(names, dur, g=0.0, attack=.3, release=.9, apart=0.0, close=None, start=3.0):
    """Wine glasses. With apart, two sets that far out of tune with each other; with close, they slide
    together over that many seconds, the way a picture comes into focus."""
    out = np.zeros((int(dur * SR), 2))
    for i, n in enumerate(names.split()):
        for s in ((-1, 1) if apart else (0,)):
            kw = dict(bend=(s * apart, close)) if apart and close else {}
            y = note("glass", n, dur, g - 3 * i * .4 - (3 if apart else 0), attack, release, start=start + 1.7 * i + (2.9 if s > 0 else 0), pan=.5 * s, **kw)
            if apart and not close:
                y = respeed(y, 2 ** (s * apart / 1200), len(y))
            out += y
    return out


# ---------------------------------------------------------------- calls
def heads_up():
    m = Mix(2.0)
    m.chord(0, "felt", [("D4", -3)], 1.6, hi=2600, wet=.5)
    m.chord(.15, "felt", [("A4", 0)], 1.8, hi=2600, wet=.5).add(.15, note("chime", "A5", 1.7, -9), .5)
    return m.out(1.8, -7)


def figure(m, at, g=0.0, step=.17, inst="felt", up=False, hold=1.8, hi=4200):
    """D, G, A: the call. It stops on the two notes that want to move."""
    seq = (("D4", "D5"), ("G4", "G5"), ("A4", "A5")) if not up else (("G4", "G5"), ("A4", "A5"), ("D5", "D6"))
    for i, (a, b) in enumerate(seq):
        last = i == 2
        d = hold if last else .55
        v = g + (0 if last else -3 + i)
        m.add(at + i * step, note(inst, a, d, v - 2, hi=hi, pan=-.12), .3)
        m.add(at + i * step, note(inst, b, d, v - 4, hi=hi, pan=.12), .3)
        m.add(at + i * step, note("chime", b, d, v - 7), .4)


def call():
    m = Mix(3.1)
    m.add(0, latch(-17, deep=False), .1)
    figure(m, .02)
    m.chord(.36, "felt", [("D3", -5), ("A3", -8)], 2.5, hi=2400, wet=.3)
    m.add(.30, glasses("G5 A5", 2.5, -9, attack=.35, release=1.3, apart=5), .4)
    m.add(.36, hit("drum_pp", 1.0, -13, hi=500, release=.8), .2)
    return m.out(1.7, -8)


def call_again():
    m = Mix(3.7)
    m.add(0, latch(-13), .1)
    figure(m, .02, step=.155, inst="firm", hold=1.0, hi=5200)
    figure(m, .98, 1.5, step=.155, inst="firm", up=True, hold=2.2, hi=5600)
    for at, g in ((.33, -4), (1.29, -1)):
        m.chord(at, "firm", [("Bb2", 0), ("F3", -4), ("D4", -7)], 2.3, g, hi=3200, roll=.008, wet=.3)
        m.add(at, hit("drum_mp", 1.2, g - 5, hi=700, release=.9), .2)
    m.add(.2, glasses("G5 A5", 3.3, -7, attack=1.1, release=1.2, apart=9), .4)
    return m.out(1.6, -9)


def alarm_ring():
    """Twelve seconds that climb D, B flat, C and stop one chord short of home."""
    m = Mix(12.6)
    beat, bar = .5, 2.0
    bass = [("D2", "D3", "A3"), ("D2", "D3", "A3"), ("Bb2", "D3", "F3"), ("Bb2", "D3", "F3"), ("C3", "E3", "G3"), ("C3", "E3", "G3")]
    drum = {"D": timp_to("D3"), "B": timp_to("Bb2"), "C": timp_to("C3")}   # the timpano, retuned to each bass note
    for b in range(6):
        t, rise = b * bar, b / 5
        lo, mid, top = bass[b]
        for i in range(8):                                                # the running left hand
            n = (mid, top, "D4" if b < 4 else "C4", top)[i % 4]
            m.add(t + i * beat / 2, note("firm", n, .42, -10 + 5.5 * rise + (2 if i % 4 == 0 else 0), release=.16, hi=3000 + 2200 * rise, pan=-.25 + .12 * (i % 4)), .22)
            m.add(t + i * beat / 2, blade(i + b, -15 + 5 * rise), .1)
        for k, (o, g) in enumerate(((0, 0), (.25, -5), (1.0, -2), (1.25, -6))):
            m.add(t + o, hit("timp" if k % 2 == 0 else "timp2", .9, g - 5 + 4 * rise, hi=1100, semis=drum[lo[0]], release=.6), .22)
        m.add(t, note("firm", lo, 1.9, -4 + 2 * rise, hi=2600), .2)
        figure(m, t, -1.5 + 2 * rise, step=.25, inst="firm", hold=1.1, hi=6000)
        if b >= 2:
            figure(m, t + 1.0, -2 + 2.5 * rise, step=.25 if b < 4 else .165, inst="firm", up=True, hold=.7, hi=6500)
    m.add(1.0, glasses("G5 A5", 11.0, -9, attack=6.0, release=.25, apart=11, start=2.0), .3)
    s = raw(HITS["swell_long"]).mean(1)
    peak = int(np.argmax(np.convolve(s ** 2, np.ones(4800) / 4800, "same"))) / SR
    m.add(8.0, hit("swell_long", 4.0, -7, lo=500, at=max(0, peak - 4.0), release=.04, attack=1.2), .2)
    m.add(10.0, hit("timp_roll", 2.0, -8, semis=timp_to("C3"), at=2.0, release=.06, attack=1.2), .2)
    x = m.x                                                               # it is cut off, not finished
    n, e = int(12.0 * SR), np.ones(len(x))
    e[n:] = 0
    e[n - 960:n] = np.linspace(1, 0, 960)
    m.x, m.wet = x * e[:, None], m.wet * e[:, None]
    return m.out(1.1, -11)


# ---------------------------------------------------------------- work


def time_up():
    m = Mix(3.4)
    m.add(0, note("felt", "A4", 1.6, 0, hi=3000), .4).add(0, note("chime", "A5", 1.5, -6), .5)
    m.add(.62, note("felt", "G4", 2.6, 0, hi=3000), .4).add(.62, note("chime", "G5", 2.5, -6), .5)
    m.chord(.62, "felt", [("D3", -3), ("G3", -6)], 2.7, hi=2000, wet=.35)
    m.add(.1, note("bowed", "D5", 3.2, -8, attack=.8, release=1.6), .45)
    return m.out(1.9, -8)


def done():
    """The held G steps down to F sharp, and the lens locks."""
    m = Mix(2.2)
    m.add(0, latch(-7), .1)
    m.add(.0, note("felt", "G4", .16, -7, hi=3600, release=.08), .2)
    m.chord(.085, "felt", [("D3", -5), ("A3", -8), ("D4", -5), ("F#4", 0)], 1.9, hi=3600, roll=.006, wet=.3)
    m.add(.09, note("chime", "F#5", 1.7, -5), .4).add(.10, note("chime", "D5", 1.6, -9), .4)
    m.add(.09, glasses("F#5 A5", 1.9, -13, attack=.10, release=1.4), .45)
    return m.out(1.6, -9)


# ---------------------------------------------------------------- the day
def sign():
    """A day's worth of notes pulled together. The lock lands at 1.14 s, with the ring."""
    L = 1.14
    m = Mix(4.4)
    m.add(0, glasses("D5 A5", 4.2, -3, attack=.9, release=2.4, apart=46, close=L), .35)
    for i, n in enumerate("A3 D4 E4 A4 D5 E5".split()):
        m.add(.16 + i * .145, note("chime" if i > 2 else "felt", n, .7, -13 + i * 1.1, hi=3200, pan=(-.5, .4, -.3, .5, -.2, .2)[i]), .45)
    s = raw(HITS["swell"]).mean(1)
    peak = int(np.argmax(np.convolve(s ** 2, np.ones(4800) / 4800, "same"))) / SR
    m.add(0, hit("swell", L, -13, lo=700, hi=8000, at=max(0, peak - L), attack=.5, release=.05), .3)
    m.add(L, latch(-4), .12)
    m.chord(L, "felt", [("D2", -2), ("D3", -1), ("A3", -4), ("E4", -5), ("A4", 0)], 3.1, hi=3400, roll=.009, wet=.35)
    m.add(L + .02, note("chime", "D5", 2.8, -6), .45).add(L + .04, note("chime", "E5", 2.8, -9), .45)
    m.add(L, hit("drum_mp", 1.4, -5, hi=800, release=1.1), .2)
    return m.out(2.1, -8)


def day_resolved():
    """B flat, C, a breath, then D major. It lands at 1.78 s, as the ring closes."""
    L = 1.78
    m = Mix(7.0)
    m.chord(0, "felt", [("Bb2", -1), ("F3", -4), ("Bb3", -6), ("D4", -4), ("A4", 0)], 1.5, hi=3000, roll=.026, wet=.35, release=.5)
    m.chord(.84, "felt", [("C3", 0), ("G3", -4), ("C4", -6), ("E4", -4), ("G4", 0)], 1.2, 1.0, hi=3400, roll=.022, wet=.35, release=.4)
    m.add(.05, glasses("D5 A5", 1.75, -9, attack=.8, release=.2, apart=26, close=1.6), .4)
    m.hush(L - .17, .165)
    m.add(L, latch(-5), .12)
    m.chord(L, "firm", [("D2", 0), ("D3", -1), ("A3", -4), ("D4", -5), ("F#4", 0), ("A4", -2)], 5.0, hi=4400, roll=.011, wet=.35, release=3.0)
    for i, n in enumerate("F#5 A5 D6".split()):
        m.add(L + .06 + i * .11, note("chime", n, 4.2, -5 - 2 * i, pan=(-.3, .3, 0)[i], release=2.5), .5)
    m.add(L, glasses("F#5 A5 D6", 5.1, -7, attack=.5, release=3.6), .5)
    m.add(L, hit("drum_mf", 2.2, -1, hi=900, release=1.8), .25)
    m.add(L, hit("cymbal", 3.5, -14, lo=1500, hi=9000, release=3.0), .3)
    return m.out(2.6, -8)


# ---------------------------------------------------------------- finishing
#            name             loudness  what it is for
KIT = [
    ("heads_up", heads_up, -28, "Ten minutes before"),
    ("call", call, -18, "On time"),
    ("call_again", call_again, -15, "Three minutes late"),
    ("alarm_ring", alarm_ring, -10, "Six minutes late, until you act"),
    ("time_up", time_up, -19, "The planned time has passed"),
    ("done", done, -18, "One item finished"),
    ("sign", sign, -19, "The day is signed"),
    ("day_resolved", day_resolved, -16, "Nothing left open"),
]


def true_peak(x):
    return 20 * np.log10(np.abs(resample_poly(x, 4, 1, axis=0)).max() + 1e-12)


def master(x, target):
    x = cut(x, 38)
    for _ in range(5):
        x = x * db(target - loudness(x))
        a = np.abs(x)
        over = a > .62                                    # round off the few peaks above this
        x = np.where(over, np.sign(x) * (.62 + .24 * np.tanh((a - .62) / .24)), x)
    x = x * db(min(0, -1.2 - true_peak(x)))
    tail = np.abs(x).max(1) > db(-72)
    n = min(len(x), len(x) - int(np.argmax(tail[::-1])) + int(.02 * SR))
    return shape(x[:n], .0005, .03)


def write(path, x):
    r = np.random.default_rng(1)
    d = (r.random(x.shape) - r.random(x.shape)) / 32768
    pcm = np.clip(np.round((x + d) * 32767), -32768, 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "2", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", path + ".ogg"], input=pcm, check=True)


def build(out, only=()):
    os.makedirs(out, exist_ok=True)
    for name, fn, target, use in KIT:
        if only and name not in only:
            continue
        x = master(fn(), target)
        write(os.path.join(out, name), x)
        print(f"{name:14s} {len(x) / SR:6.2f} s  {loudness(x):6.1f} LUFS  peak {true_peak(x):5.1f}  {use}")


if __name__ == "__main__":
    a = sys.argv[1:]
    if a[:1] == ["fetch"]:
        fetch()
    elif a[:1] == ["build"] and len(a) > 1:
        build(a[1], a[2:])
    else:
        print(__doc__)
