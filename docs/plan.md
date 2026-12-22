# Build plan

Five milestones. Each one ends with an app that is useful on its own, and each is a few pull requests.
The order follows the technical design's build order. Tick a box in the pull request that finishes it.

What each part does is in the [concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and the
[technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF); this page only says what to build when.

## 1. Skeleton

Done. A merge to `main` puts a signed APK on the Releases page.

## 2. Logging

Done, and in daily use since 22 December 2026. A day can be logged entirely in Ripple, offline too: words, photos and
dictation, read by Claude and corrected by tap or in words. Everything can be exported and restored.

*Check on real use:* are readings right often enough that correcting them is rare? Do the check sheet, the mic and
renaming a meal earn their place?

**Decided by Ahmed**

- One entry is one meal. Two meals are two entries; the app never splits one.
- Entry detail shows a food's tags. When there are many, they are collapsed.
- Dictation listens inside Ripple until he taps Done, since the phone's own prompt stops at a pause.
- Unattended backup does not have to come before the imports. Until it exists, his own export is the only copy.

**For Ahmed**

- **After some weeks of use:** does he often want to tap how a day was on the morning after? Today only takes taps for
  today, and an earlier day's tap can be deleted but not set again. Assumed: rarely, and words will do ("yesterday was
  meh"). If often, the same taps go on Overview's day.

## 3. Imports and Overview

Built. Overview shows meals, symptoms, sleep, workouts and any glucose by day, week and month. Sleep and workouts come
from Garmin through Health Connect, glucose from Juggluco, and the old record from old Ripple's export.

- [ ] The old-Ripple release that exports the zip (in `AhmedAyad89/glucolens`): built, and waits for step 1 below

**Decided**, and still to do

- An HRV line in Overview only if Garmin turns out to write HRV to Health Connect.
- "Import from old Ripple" leaves Settings, with its code, once Ahmed has moved over and stopped using old Ripple. The old
  names and numbers stay with the entries.

**For Ahmed**

- Dictation sends what he says to the phone's speech service, which may use the internet, while the rules say that data
  goes only to the Claude API. Is that service allowed, or must speech stay on the phone? Assumed: allowed, as with the
  speech prompt before.

**Phone check, for Ahmed**

In this order: about 20 minutes, a look the next morning, and an hour's wait if a sensor is worn. Tell Claude about
anything that is not as described.

1. **Publish old Ripple's update.** Signed in to GitHub, open [the prepared
   release](https://github.com/AhmedAyad89/glucolens/releases/new?tag=v0.4.0&target=main&title=v0.4.0) and tap
   "Publish release". Its APK appears some minutes later; go on meanwhile.
2. **Make a safety copy.** In Ripple's Settings tap "Export everything", and note how big the zip is; the phone's
   Files app shows it. Then install the [newest Ripple](https://github.com/AhmedAyad89/Ripple/releases/latest),
   v0.1.62 or later, over the one you have. Don't import with an earlier one.
3. **Dictate** a few sentences with a pause of about 10 seconds. Are all the words there after Done? Does the phone
   beep at the pause? Then its speech service ends there and Ripple starts it again, which can drop a word. Dictate
   again, press the power button and unlock: the green microphone dot must be gone, and the words still there.
4. **Connect Garmin.** In Garmin Connect, turn on sharing with Health Connect. In Ripple's Settings tap Garmin and
   allow everything, past data and background access too. After a minute or so the row says when it last read.
5. **Compare.** Overview shows last night's sleep and the recent workouts, with the times Garmin Connect shows. Tap a
   day in the week, go back, tap "Month" and slide a finger across the chart: is a day easy to hit?
6. **Export again, before the next step.** Is the zip more than about 10 MB bigger? Then heart rate needs a smaller
   form.
7. **Move the old record over**, before 20 January 2027: meals older than 2 months come over without ingredients.
   Install `Ripple-0.4.0.apk` from [old Ripple's releases](https://github.com/AhmedAyad89/glucolens/releases) over the
   old app. If Android refuses, **don't uninstall it**: that deletes the old record. In old Ripple's settings tap
   "Export for new Ripple", then in the new one "Import from old Ripple". Are the old meals and nights in Overview,
   with their photos? Keep that zip.
8. **Glucose, only if a sensor is worn.** Switch on "Glucose sensor" in Ripple's Settings. In Juggluco tick app.ripple
   under Settings, Exchange data, Glucodata broadcast. Close Ripple for an hour: does Overview's day have that hour?
   If there are many gaps, Claude looks again at how to fetch missed readings.
9. **Next morning.** How long after waking does the night appear? In Health Connect, does Garmin Connect write "Heart
   rate variability"? If not, there is no HRV to show.

## 4. Days and the long view

**Done when** every day has levels that match how it felt, and any food can be looked up.

- [x] The day build in `core`: levels for overall, gut, sleep and energy, rebuilt when something changes.
      An entry whose time is corrected to another day touches both days
- [x] Tests for it: example weeks with known answers, and a few properties, such as "a tap always wins"
- [x] Levels on Overview: solid for a tap, dashed for a guess, a gap for an unlogged day
- [x] The six-month zoom
- [ ] Search, and a page for any food, tag or symptom
- [ ] The sleep level from the watch, against his usual. Until then it comes only from taps and words

It can start before milestone 3's phone check is done: the day build is tested on made-up weeks. The rules for sleep are
settled only once real nights have come in.

*Check on real use:* tune the rules against days tapped by hand. Words on sleep written late in the evening, such as
"can't fall asleep" at 23:40, count for the day that is ending, and only after midnight for the coming morning: is that
ever wrong?

**For Ahmed**

- The rules say that a guess is dashed. In six months the blocks are too small for dashes, so a guess is paler there.
  Assumed: that is fine.

## 5. Coach

**Done when** the coach has written a weekly note worth reading, and a trial has been started by talking to it.

- [ ] Show the Coach tab, which is hidden until it works
- [ ] Choose the coach's model by trying a few real questions
- [ ] The conversation, with the read-only tools (`get_days`, `run_query`, web search)
- [ ] A test that throws hostile queries at `run_query`: none may write
- [ ] The notebook: notes with history, and the two pinned ones
- [ ] Trials, and their spans on Overview
- [ ] The daily look, the weekly review and the one weekly notification

## Not in these milestones

Kept for when use shows the need: multi-day loads, fixed analysis functions, more Overview views, the Garmin stress
score, saved dishes, keeping voice recordings, merging two names for one food, unattended backup, emulator tests in CI,
custom lint rules, letting the reader see earlier entries ("same as yesterday"), a smaller APK.
