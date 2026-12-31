<p align="center"><img src="docs/pictures/banner.webp" alt="Five screens of RESOLVE in the dark theme: the year, a day being signed, today, the timer and the full alarm" width="100%"></p>

# RESOLVE

**Plan the year. Finish the day.**

[![Build](https://github.com/clintdoesdev/Resolve/actions/workflows/build.yml/badge.svg)](https://github.com/clintdoesdev/Resolve/actions/workflows/build.yml) &nbsp;Android 8 and newer &nbsp;·&nbsp; GPL-3.0 &nbsp;·&nbsp; No account, no ads, no internet permission

RESOLVE is an offline Android planner that makes sure a day gets finished. Give a goal a number for this quarter and a step to repeat. The steps fill your days by themselves, you sign each day in the morning, and the app keeps calling until everything on it is done, moved or dropped.

> **Early version.** Every push runs the tests and then a script that uses the app on Android 8, 11, 15 and 16. What it still needs is weeks on real phones. If an alarm does not ring on yours, [tell me](https://github.com/clintdoesdev/Resolve/issues/new/choose).

## How a day works

<img src="docs/pictures/signing.webp" align="right" width="230" alt="Signing a day: the glass is pulled up, the ring closes and turns green, and the day opens">

1. **Sign it.** In the morning you pick from what your goals ask for and what you added yourself. Three things can be musts. Pull the glass up and the list is locked.
2. **Do it.** Each thing calls at its time. Start it and a timer runs on your lock screen.
3. **Answer it.** At night everything open needs one answer: done, moved or dropped. Nothing can be deleted from a signed day, and something that has moved three times has to shrink or go.
4. **Learn from it.** RESOLVE keeps how long things really take and why they move. When a goal slips, it shows three honest ways out: do more, take longer or aim lower.

You can type the way you talk. "Call landlord tomorrow 10am 15 min" fills in the date, the time and the length.

<br clear="right">

## Days in a row

Every day you close adds a link to a chain, and so does a rest day you planned. Miss one, and a spare link takes its place by itself. Seven days in a row earn a spare, and two can wait. With none left, two days with every must kept mend the chain.

Activity counts what got done, never what was planned: a light for every day of the year, the hours behind it, and a chain for each goal. When a chain of three days or more would end tonight, the app says so once, half an hour before closing time.

## When it is hard to begin

- **Two minutes.** Something that was moved twice offers two minutes of itself. After that you may stop, and it counts as a start.
- **One thing after another.** A morning of small things is one item with parts. The timer walks you through them, and says when the next one begins.
- **Your own voice.** Hold the glass and say why a goal matters. You hear yourself in the last round of an alarm.
- **Tougher stops.** A must can want twenty steps, the code on your coffee or a photo before its alarm ends.
- **Best hours.** When you really finish things, hour by hour, and what would do better at another time.
- **Big days.** An exam, a launch or a race comes closer as glass, and one tap spreads the work before it over the days that have room.
- **The jar.** A missed must can cost money. You choose how much and who gets it. RESOLVE only counts.

## A quarter

Each of the four quarters has its own light, and the app changes into it by itself. At the end every goal gets an answer: it carries on, it changes, or it stops. Then the next quarter is planned in weeks. Slide a number, and see what it takes out of the hours you have.

## The end of a year

On the last evening RESOLVE looks back: the days you closed, the longest run, where the hours went, and what never stopped moving. You can write a letter that stays sealed until next December. After midnight you pull the sun up, choose three goals at most, and sign the new year.

<img src="docs/pictures/turn.webp" alt="Five more screens: 34 days in a row, a week as a circle of seven rings, the first light of a new year, the year in review, and a new quarter in its own light" width="100%">

## The alarm

What happens when you ignore something is up to you, for each thing.

| | Quiet | Firm | Relentless |
| --- | --- | --- | --- |
| 10 min before | | a heads-up | a heads-up |
| On time | a call | a call | a call |
| 3 min late | | a second call | a second call |
| 6 min late | | a last call | **the full alarm**, over the lock screen, three rounds |
| After that | | | a reminder every half hour until the day closes |

It can be the only alarm app you have. RESOLVE sets its own alarms and needs no clock or calendar app next to it. Switch on the wake-up alarm, and it wakes you too: three rounds, until you pull the glass up.

Only a must can be relentless. Nothing makes a sound at night, on a rest day or during a phone call. However an alarm is locked, you can always move the thing or drop it.

The app itself is quiet. It has eight sounds: five for alerts, and three for done, signed and resolved, which one switch turns off. Buttons, sliders and pages make none.

## Does it ring on your phone?

An alarm app is worth as much as its alarms, and many phones close apps at night. So RESOLVE checks every setting that could silence it and opens the right page to fix it. **Alarm log → Test a whole night** sets twenty silent alarms until morning and shows how late each one was.

| Phone | Android | Result |
| --- | --- | --- |
| Emulator, on every push | 8, 11, 15, 16 | A call with the screen off. The full alarm over a locked screen, also with battery use set to Restricted. Both again after a restart, before anyone has unlocked the phone. The camera, the microphone, the midnight between two years, and a wake-up alarm the morning after |
| Emulator, only the alarms | 9, 10, 12, 13, 14 | The full alarm over a locked screen, also with battery use set to Restricted, and again after a restart, before anyone has unlocked the phone. The wake-up alarm |
| Yours | | [Share your log](https://github.com/clintdoesdev/Resolve/issues/new/choose) |

## Try it

Betas are on the [releases page](https://github.com/clintdoesdev/Resolve/releases), and need no account. A preview of every change is attached to the last green run of [Build](https://github.com/clintdoesdev/Resolve/actions/workflows/build.yml?query=branch%3Amain+is%3Asuccess): open the run, and tap `resolve-preview.apk` at the bottom. GitHub asks you to sign in for that. It installs next to a real release, so the two never mix.

Or build it yourself, with JDK 21 and the Android SDK:

```sh
git clone https://github.com/clintdoesdev/Resolve.git
cd Resolve
./gradlew :app:assemblePreview
```

## How it is built

Kotlin and Jetpack Compose, in five modules.

| Module | What it does |
| --- | --- |
| [`planner`](planner) | The rules: drafting a day, the pace of a goal, what rings next, reading a typed line. Plain Kotlin, without Android and without a clock of its own, so every rule is a fast test. |
| [`data`](data) | Room, settings and backup. The only way in is `Store`, and every change goes through the rules in one transaction. |
| [`alarm`](alarm) | Sets one alarm for the next thing that rings and works the rest out when it fires. Survives a restart, even before the first unlock. |
| [`design`](design) | Both themes, the glass, the sounds and the vibration. |
| [`app`](app) | The pages, the pop-ups for new users, and seven widgets. |

A few choices that shaped it:

- **The glass is one shader.** [`lens.agsl`](design/src/main/res/raw/lens.agsl) works on the whole screen from Android 13 up. It makes what is behind the ball larger, turns it over at the edge, splits the colours a little, and mirrors a window that stays in its place while the ball moves. Older phones get a glass that is painted without a shader, and so does any phone that can not keep up.
- **No internet permission, and a test that keeps it that way.** That is also why the widgets are plain system widgets: the usual library brings a network permission along.
- **It asks when you ask.** The camera and the microphone are for the tougher stops and your own voice, and Android only asks for them when you use those. Steps are counted from how the phone moves, which needs no permission at all.
- **The pictures above are not mock-ups.** The tests draw every page of the real app, so a change to a page shows up as a change to a picture: `SHOTS=pictures ./gradlew :app:testDebugUnitTest`.
- **The sounds are recordings.** A Steinway, wine glasses and hand chimes, arranged by [a script](tools/make_sounds.py). The three calls are one phrase that never ends, until something is finished.

<img src="docs/pictures/light.webp" alt="The same screens in the light theme, ending with a resolved day" width="100%">

## Help

Reports from real phones help the most, above all from Infinix, Tecno, Xiaomi, Oppo, Vivo and Huawei. For code, open an issue first when it changes how something works. [`CLAUDE.md`](CLAUDE.md) holds the rules of the app, for people and for coding agents.

## Licence

The code is free under the [GPL-3.0](LICENSE): use it, change it, share it, and keep it open. The name and the logo stay with this app, see [BRAND.md](BRAND.md). Work by others is listed in [LICENSES.md](LICENSES.md).

Made by [ClintDoesDev](https://clintdoesdev.site), a full-stack developer who is open for work: [portfolio](https://clintdoesdev.site) · [email](mailto:clintdoesdev@gmail.com) · [X](https://x.com/clintdoesdev)
