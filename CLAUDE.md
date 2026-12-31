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

- A change of plan goes through `Rules.edit`, so that what runs, what rings and what the lock screen says stay in step with it. Something that runs and gets a later time waits again. A repeating step takes the open items it already made along (`Store.follow`).
- Never fill in what nobody said. An item without a length has `minutes = 0` (`Item.endless`): its timer counts up, there is no "time is up", and pages leave the length out (`Say.length`).
- Only a button starts something, and more than 15 minutes before its time it asks first (`Item.early`). A start that came too early can be taken back (`Store.wait`).
- `planner` never imports `android.*`. The time is passed in, never read inside.
- `Store` is the only way to the database. A change is one transaction, goes through `Rules`, and calls `changed`, which sets the alarms again and redraws the widgets.
- When a table changes, the version of the database goes up. `data/schemas` keeps every version, and `MigrationTest` updates a real one of the old kind. New columns in a backup need a default, so old files still open.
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

A routine has one more: when the time of a part is over, `heads_up` at half volume says that the next one begins.

The day itself has three more: signing in the morning, closing time and every half hour after it, and the evening save. That one comes half an hour before closing time, once, and only when a chain of three days or more would end tonight and no spare link would hold it.

RESOLVE is the only alarm app its owner needs. It sets everything itself, and never asks for a clock or calendar app or its permissions: `AppTest` checks that. The wake-up alarm, when switched on, takes the place of the quiet note in the morning. It is a full alarm of three rounds and ends for the day in one of three ways: the glass is pulled (`Alarms.awake`), "Sign the day" is opened from its notification, or the day is signed after that time. A day that was signed at night still rings. Whoever gives an item a time that will be silent is told so on the add page.

- Only the three musts of a day can be relentless, and a must needs a start time.
- A full alarm is three rounds, five minutes apart. A round is six rings: 12 seconds of sound, 10 of rest, at a volume of 0.5, 0.7, 0.85, then 1.
- A call has three answers: Start, 10 min, Can't. "10 min" works twice for one item. "Can't" opens Move and Drop.
- Only the next alert of an item is ever set. When it fires, the one after it is worked out from scratch.
- Calls and full alarms use `setAlarmClock()`. Alarms are set again after a restart, before the first unlock, after an update, and when the clock or the time zone changes.
- The alarm sound plays from the foreground service with `USAGE_ALARM`. Notification channels have no sound of their own, because it could never be changed.
- With battery use set to Restricted, Android 9 to 13 start the service and then ignore `startForeground()` without a word: there is sound, but no notification, and so no page. `RingService.hold` looks that up and posts the notification itself. The page then asks again (`Alarms.soundHere`) until Android lets the service hold on. Android 9 never does, and there the sound lasts as long as the page is open.
- **Never post a full-screen notification while the alarm's page is open.** Android shows it as a card, keeps it, and opens the page again right after it was closed. What the page causes is posted with `over = true`.
- **A tougher stop is never a trap.** Twenty steps, a code or a photo can stand before the pull that ends a full alarm. Move, Drop and the silence button stay, and `Stop.orSwipe` makes it a swipe again when the phone can not do it: no permission, no code, no sensor, or not unlocked since the restart. "Start" on the notification of such an alarm opens its page.
- **Ring first, write after.** `Alarms.rang` starts the sound before anything goes in the log, and what goes through the database there goes through `careful`. A phone that is full must never keep an alarm quiet.
- Before the first unlock after a restart there is no database, no home screen and no widget. What is answered on the lock screen then waits in the plan file, and `replay` writes it down at the unlock.

## Days in a row

`planner/Chain.kt` works the chain out from the days, and nothing about it is stored.

- A resolved day and a planned rest day add a link. A missed day uses up a spare link by itself, or ends the chain.
- Every seven days earn a spare link, and two can wait. Without one, the chain is mended when every must is kept on the next two days.
- `History` holds every day so far. It is loaded once, in `Shell.history`, and the chain, the record, the activity, the year book and the widgets read from it.
- A light for a day is how much got done, never how much was planned.

## A quarter and its light

- Every quarter has a light: ember, rose, sun, ice. `Look.lit` puts it where ember is, so `look.ember`, `look.emberWash` and the glass already have it. Never write a colour of a light into a page. `InLightOf` gives a page the light of another quarter.
- Lime for done and violet for moved stay the same all year.
- A quarter is closed on one page, with one answer for each target. Whether it landed is worked out in the store and never asked.
- `Ask` works out what a number costs in a week. A number that stays leaves the steps of its owner alone.

## The extras

- **Parts.** A routine is one item. Its parts are kept as lines ("10 Read ten pages"), its length is their sum, and `Item.spot` says which one is on. Nothing about a part is an answer: the item is done, moved or dropped as a whole.
- **Two minutes** start the item for real. "Enough for now" is a normal move with the reason "Too big".
- **Own voice.** One recording for each goal, twenty seconds at most, in the app's folder and in the backup. It plays in the rests of the last round, and only after the first unlock.
- **The camera** is Android's own, in `Camera.kt`, and open only while its page can be seen. `Codes` reads what it sees. `Walk` counts steps from the accelerometer, so nobody is asked for anything.
- The camera and the microphone are asked for at the moment they are used, with `rememberAsk`, and everything works without them.
- **The jar** only counts. What a rough day moves, and what was not needed after all, costs nothing.
- **Best hours** stay quiet until three hours of the day have three things in each. The numbers are said as they are.

## The turn of a year

On 31 December the Today page leads to the last evening, and the first time the app is open in a new year it starts with the first light, once (`seen` has `light-2027`). `YearNote` keeps the letter and the signature. A sealed letter can not be opened before 31 December: the store refuses to change it, and the page does not show it. A year is signed for three goals at most. Pages of a year that has too little in it are left out, and never filled up.

## Sound

There are **eight sounds, and there will not be more**. Five are alerts: heads-up, first call, second call, full alarm, time is up. Three mark a moment: done, day signed, day resolved. One switch in Settings turns those three off.

Taps, sliders, swipes, pages, the glass, moving, dropping and saving are silent. A choice may give a very light vibration (`shell.tick()`). A planner that clicks and chimes is a toy.

- All sounds are recordings, arranged by `tools/make_sounds.py`. Never add a synthetic or generated one.
- The calls are three chords of one phrase, and only finishing something resolves it. Never play `DONE`, `SIGN` or `DAY_RESOLVED` for anything else.
- `Sound.lands` is the moment the last chord hits. The ring on the screen closes at the same moment.

## Look

- Dark comes first, and light has to be as good. Colours are in `Look.kt`.
- Three colours have one meaning each: ember, or the light of the quarter, needs you now, lime is done, violet is moved. An icon or a position always says the same thing.
- Headlines are two lines, light and then bold. Every time and count uses even figures (`figures = true`).
- One big button on a page, at the bottom. Nothing to touch is smaller than 48 dp.
- One step is one change of pages: `nav.start(Route.Today, Route.Resolved(day))`, never Today and then the next page a moment later. It looks hurried, and NavDisplay 1.2.2 fails when a change begins just as another one ends. 1.3 has that repaired.
- A button that writes something ignores a second press right after the first (`Modifier.press(once = true)`, which every `Pill` has).
- Words: say the fact, then offer the choice. No cheering, no guilt, no exclamation marks.

## The glass

One lens for the whole app, drawn by `LensBox` over everything on the screen. `LensDriver` moves it, and `lens.agsl` bends what is under it.

- It is clear glass, the way a drinking glass is. The page shows through it, larger in the middle and turned over at the edge. A window up on the left shines on it, and a fainter one comes back from the far wall. That window hangs still in the room, so its picture slides when the glass moves. What is behind the glass has to stay visible: do not make the body milky to hide something.
- It bends less while there is a word to read in it (`Part.BEND`).
- It needs Android 13. Older phones, and slow ones, get `FlatLens`: the same light and reflections, and the page drawn once more inside the glass, larger and turned over at the edge, instead of bent. Change `lens.agsl` and `FlatLens.kt` together. `OLD=1` draws the pictures for those phones, and `OLD=8` the way Android 8 paints them: it can not combine two gradients in one shader.
- A pull ends in a flight. The page stays for `LEAVE` seconds after the glass was let go, so the glass can be seen passing over it (`pullFade`), and only then `pullDone()` is called.
- `Pace` watches the frames while it moves. A phone that can not keep up switches to the painted glass by itself, and Settings → Simple glass overrules that.
- While there is glass on the screen, the page under it is kept as one picture (`LensBox`), and that is where the glass takes from. So a glass that moves over a still page costs nothing on the page. What moves on the page is still drawn.
- When someone asked Android for less movement, the glass changes at once (`calm`).
- Only a closing ring runs on a fixed time, because it has to land with the sound. Everything else is on springs, so it can be grabbed at any moment.
- The loop has to come to rest. A page that keeps it running draws sixty pictures a second for nothing, and `LensDriverTest` checks for that. A timer of ten minutes or more needs one a second, so `timeLeft` does not ease steps that nobody can see.
- A page that is built around the glass uses `Hero`: a bar, room for one picture, words, a button. On a phone that lies on its side the words are next to the picture, so everything is placed by `room.x` and `room.y`. The picture lies under the glass and is bent by it. Numbers go in `onTop`, and in an `inGlass()` style, because the glass does not grow with the text of the phone.
- Rings of light are painted once by `RingArt` and then only copied. Small chains, also those on widgets and in notifications, are drawn by `Links`.

## Pop-ups for new users

`guide/Guide.kt` holds all of them. The tour points at each part of the app after the first set-up. The others show once, the first time something happens, such as signing a day. A new page that needs explaining gets one with `Modifier.spot("name")` and one `Tip`. Settings → Show the tips again brings them all back.

## Android 10

It gives up on a window that waits half a second for room to draw, which happens to a slow phone that has just woken up. The last picture then stays, and nothing moves any more. `keepDrawing()` notices that and has the window laid out again. Every activity calls it in `onCreate`. `phone_check.py` brings that moment about on purpose.

## Checking your work

```sh
./gradlew :planner:test testDebugUnitTest lintDebug
```

- `AppTest` uses the app the way a person does. Add a flow there when you add one to the app.
- `ShotsTest`, `MomentsTest` and `WidgetsTest` draw real pictures of every page when `SHOTS` names a folder. Look at them after every change to a page, in both themes: `SHOTS=/tmp/shots THEMES=DARK,LIGHT ./gradlew :app:testDebugUnitTest --rerun --tests '*ShotsTest'`. `ONLY=streak,eve` draws a few of them, `SIZE=+w360dp-h640dp` a small phone, `SIZE=+w844dp-h390dp-land` one on its side, `FONT=1.5` large text, `BOLD=1` the bold text of a phone's settings, `PLAIN=1` the simple glass and `OLD=1` a phone below Android 13. `FILM=1` lets the `film` tests of `MomentsTest` draw a pull picture by picture. Without `--rerun`, Gradle does not notice that one of these changed.
- `tools/phone_check.py` uses the preview app on a phone or an emulator, with a call, a full alarm, a restricted battery setting, a restart, the midnight between two years and a wake-up alarm the morning after. GitHub runs it on four versions of Android after every push to `main`, and keeps the pictures. Run workflow checks the alarms (`--alarms`) on five more.
- Never call a change to the alarms finished before that script passes.

## GitHub

- Push to `main`. A green Build run has the preview app attached.
- A tag makes a release: see `docs/release.md`.
- The maker is ClintDoesDev, and the package is `com.clintdoesdev.resolve`. No company name goes in the code, the app or the documents.
- Never put a signing key, a password or a private recording in the repo. The preview key is public on purpose.
