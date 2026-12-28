# RESOLVE

An offline Android planner. Yearly and quarterly goals become a short list for today, and alerts keep climbing until every item is done, moved or dropped.

Read this file before every task. If a request breaks one of the rules below, say so before writing code.

## Rules that never bend

1. An item is always in exactly one state: `OPEN`, `RUNNING`, `DONE`, `MOVED` or `DROPPED`.
2. Nothing can be deleted from a signed day.
3. A day closes only when nothing on it is open.
4. Moving an item makes a new item on the new day, links the two, and adds one to its move count. After three moves it can only shrink or be dropped.
5. The app never asks for `INTERNET` or `ACCESS_NETWORK_STATE`. No analytics, no crash reports, no accounts. `AppTest` reads the merged manifest, because libraries bring permissions along.
6. The alarm stops when the item gets an answer. Silencing the sound does not close the item.
7. Nothing makes a sound in quiet hours, on a rest day or during a phone call.
8. No emojis in the app. Icons are vector drawings from Lucide.

Rules 1 to 4 live in `planner/Rules.kt`, and each has its own test.

## Modules

| Module | Holds | May depend on |
| --- | --- | --- |
| `planner` | Plain Kotlin: rules, drafting a day, pace, the ladder, reading a typed line, how numbers and dates are said | nothing |
| `data` | Room, settings, backup and the plan file that alarms read before the first unlock | `planner` |
| `design` | Both themes, type, the glass, sounds, vibration, buttons and rows | nothing |
| `alarm` | Setting alarms, the foreground service, receivers, notifications, the alarm check | `planner`, `data`, `design` |
| `app` | Pages, pop-ups, widgets, and the wiring in `Graph.kt` | all of them |

- `planner` never imports `android.*`. The time is passed in, never read inside.
- `Store` is the only way to the database. A change is one transaction, goes through `Rules`, and calls `changed`, which sets the alarms again and redraws the widgets.
- There is no dependency injection framework and no Material. `Graph` is made by hand.
- Versions are in `gradle/libs.versions.toml`. `minSdk` 26, `targetSdk` 37.

## The alert ladder

| Stage | When | Sound | Quiet | Firm | Relentless |
| --- | --- | --- | --- | --- | --- |
| Heads-up | 10 min before | `heads_up` | | yes | yes |
| Call | start time | `call` | yes | yes | yes |
| Call again | 3 min late | `call_again` | | yes | yes |
| Third call | 6 min late | `call_again` | | yes | |
| Full alarm | 6 min late | `alarm_ring` | | | yes |
| Reminder | every 30 min until the day closes | `heads_up` | | | yes |

- Only the three musts of a day can be relentless, and a must needs a start time.
- A full alarm is three rounds, five minutes apart. A round is six rings: 12 seconds of sound, 10 of rest, at a volume of 0.5, 0.7, 0.85, then 1.
- A call has three answers: Start, 10 min, Can't. "10 min" works twice for one item. "Can't" opens Move and Drop.
- Only the next alert of an item is ever set. When it fires, the one after it is worked out from scratch.
- Calls and full alarms use `setAlarmClock()`. Alarms are set again after a restart, before the first unlock, after an update, and when the clock or the time zone changes.
- The alarm sound plays from the foreground service with `USAGE_ALARM`. Notification channels have no sound of their own, because it could never be changed.
- **Ring first, write after.** `Alarms.rang` starts the sound before anything goes in the log, and what goes through the database there goes through `careful`. A phone that is full must never keep an alarm quiet.
- Before the first unlock after a restart there is no database, no home screen and no widget. What is answered on the lock screen then waits in the plan file, and `replay` writes it down at the unlock.

## Sound

There are **eight sounds, and there will not be more**. Five are alerts: heads-up, first call, second call, full alarm, time is up. Three mark a moment: done, day signed, day resolved. One switch in Settings turns those three off.

Taps, sliders, swipes, pages, the glass, moving, dropping and saving are silent. A choice may give a very light vibration (`shell.tick()`). A planner that clicks and chimes is a toy.

- All sounds are recordings, arranged by `tools/make_sounds.py`. Never add a synthetic or generated one.
- The calls are three chords of one phrase, and only finishing something resolves it. Never play `DONE`, `SIGN` or `DAY_RESOLVED` for anything else.
- `Sound.lands` is the moment the last chord hits. The ring on the screen closes at the same moment.

## Look

- Dark comes first, and light has to be as good. Colours are in `Look.kt`.
- Three colours have one meaning each: ember needs you now, lime is done, violet is moved. An icon or a position always says the same thing.
- Headlines are two lines, light and then bold. Every time and count uses even figures (`figures = true`).
- One big button on a page, at the bottom. Nothing to touch is smaller than 48 dp.
- A button that writes something ignores a second press right after the first (`Modifier.press(once = true)`, which every `Pill` has).
- Words: say the fact, then offer the choice. No cheering, no guilt, no exclamation marks.

## The glass

One lens for the whole app, drawn by `LensBox` over everything on the screen. `LensDriver` moves it, and `lens.agsl` bends what is under it.

- It needs Android 13. Older phones get `FlatLens`: the same glass without the bend.
- `Pace` watches the frames while it moves. A phone that can not keep up switches to the flat glass by itself, and Settings → Simple glass overrules that.
- When someone asked Android for less movement, the glass changes at once (`calm`).
- Only a closing ring runs on a fixed time, because it has to land with the sound. Everything else is on springs, so it can be grabbed at any moment.

## Pop-ups for new users

`guide/Guide.kt` holds all of them. The tour points at each part of the app after the first set-up. The others show once, the first time something happens, such as signing a day. A new page that needs explaining gets one with `Modifier.spot("name")` and one `Tip`. Settings → Show the tips again brings them all back.

## Checking your work

```sh
./gradlew :planner:test testDebugUnitTest lintDebug
```

- `AppTest` uses the app the way a person does. Add a flow there when you add one to the app.
- `ShotsTest`, `MomentsTest` and `WidgetsTest` draw real pictures of every page when `SHOTS` names a folder. Look at them after every change to a page, in both themes: `SHOTS=/tmp/shots THEMES=DARK,LIGHT ./gradlew :app:testDebugUnitTest --tests '*ShotsTest'`. `SIZE=+w360dp-h640dp` and `FONT=1.5` draw a small phone and large text.
- `tools/phone_check.py` uses the preview app on a phone or an emulator, with a call, a full alarm, a restricted battery setting and a restart. GitHub runs it on three versions of Android after every push to `main`, and keeps the pictures.
- Never call a change to the alarms finished before that script passes.

## GitHub

- Push to `main`. A green Build run has the preview app attached.
- A tag makes a release: see `docs/release.md`.
- Never put a signing key, a password or a private recording in the repo. The preview key is public on purpose.
