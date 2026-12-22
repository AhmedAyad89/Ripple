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
- Dictation listens inside Ripple until he taps Done, since the phone's own prompt stops at a pause. It may
  use the phone's speech service, also when that goes online.
- Unattended backup does not have to come before the imports. Until it exists, his own export is the only copy.
- How an earlier day was can be tapped too, the morning after or later, on Overview's day. Asked and decided on
  22 December 2026, built in milestone 4.

## 3. Imports and Overview

Built. Overview shows meals, symptoms, sleep, workouts and any glucose by day, week and month. Sleep and workouts come
from Garmin through Health Connect, glucose from Juggluco, and the old record from old Ripple's export.

- [x] The old-Ripple version that exports the zip (in `AhmedAyad89/glucolens`). He installed it from its build, so no
      release is needed

**Decided**, and still to do

- An HRV line in Overview only if Garmin turns out to write HRV to Health Connect.
- "Import from old Ripple" leaves Settings, with its code, once Ahmed has moved over and stopped using old Ripple. The old
  names and numbers stay with the entries.

**Phone check, for Ahmed**

In this order: about 20 minutes, a look the next morning, and an hour's wait if a sensor is worn. Tell Claude about
anything that is not as described.

1. **Install old Ripple's update.** Done on 22 December 2026.
2. **Make a safety copy.** In Ripple's Settings tap "Export everything", and note how big the zip is; the phone's
   Files app shows it. Then install the [newest Ripple](https://github.com/AhmedAyad89/Ripple/releases/latest),
   v0.1.62 or later, over the one you have. Don't import with an earlier one.
3. **Dictate** a few sentences with a pause of about 10 seconds. Are all the words there after Done? Does the phone
   beep at the pause? Then its speech service ends there and Ripple starts it again, which can drop a word. Dictate
   again, press the power button and unlock: the green microphone dot must be gone, and the words still there.
4. **Connect Garmin.** In Garmin Connect, turn on sharing with Health Connect. In Ripple's Settings tap Garmin and
   allow everything, past data and background access too. After a minute or so the row says when it last read.
5. **Compare.** Overview shows last night's sleep and the recent workouts, with the times Garmin Connect shows. Tap a
   day in the week, go back, tap "Month" and open three days: is a day easy to hit? Swipe
   between weeks: does one ever change when you only meant to scroll?
6. **Export again, before the next step.** Is the zip more than about 10 MB bigger? Then heart rate needs a smaller
   form.
7. **Move the old record over.** Done on 22 December 2026: the old entries and nights are there. Keep the zip.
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
- [x] Search, and a page for any food, tag or symptom
- [x] The taps of Today for earlier days too, on Overview's day
- [x] The sleep level from the watch, against the usual night. The numbers are a first guess, not yet tuned: 45 minutes
      under the median of the last 28 nights is meh, 90 is bad. Shipping them before trying them on his nights was Claude's
      choice, not Ahmed's. Levels are built anew from the record, so new numbers reach every old day too

*Check on real use:* tune the rules against days tapped by hand, and the sleep numbers (in `core`, `DayBuild.kt`)
against a picture of Overview's month. Words on sleep written late in the evening, such as "can't fall asleep" at 23:40,
count for the day that is ending, and only after midnight for the coming morning: is that ever wrong?
If Garmin hands over a night in pieces, one that ends between midnight and 02:00 counts for the day before, so the
morning after would wrongly look short.

**Decided by Ahmed**

- In Overview a swipe goes to the earlier or later day, week, month or half year, and lifting the finger never opens
  anything. A tap opens a day in a week. In a month and in six months it marks one, and a second tap opens it.

**Decided**, and still to do

- Search stays with foods, tags and symptoms, as in the concept. Meals by name can wait for the coach, which can search the
  words of any entry.
- Meals from more than two months before the move were never read, by Ahmed's own choice, so a page for a food, tag or
  symptom misses them, and its timeline looks as if he had not eaten it. The page has to say so. Their words and photos
  are kept, so they can still be read later if he misses them.
- A page for a food, tag or symptom gets one row for each day, not for each meal. A common tag comes up several times a
  day, and the same three marks were repeated each time.
- Nights that come in pieces are left as they are until one shows up.

**Phone check, for Ahmed**

With the [newest Ripple](https://github.com/AhmedAyad89/Ripple/releases/latest), about 5 minutes, and once more after a
week or two.

1. **Levels.** Open a few days you remember in Overview. Do the levels match how they felt? Where one is wrong, tap the
   right one.
2. **Six months.** A guess is paler here instead of dashed, since the blocks are too small for dashes. Can you tell it from
   your own taps? If so, the rule on dashes gets this exception.
3. **Look something up**, such as a food you eat often. Is the page of use?
4. **After a week or two of nights**, send Claude a picture of Overview's month, to tune the sleep numbers. Is any
   night much shorter than Garmin Connect shows? Then it may have come in pieces.

## 5. Coach

**Done when** the coach has written a weekly note worth reading, and a trial has been started by talking to it.

- [ ] Show the Coach tab, which is hidden until it works
- [ ] Choose the coach's model by trying a few real questions
- [ ] The conversation, with the read-only tools (`get_days`, `run_query`, web search)
- [ ] A test that throws hostile queries at `run_query`: none may write
- [ ] The notebook: notes with history, and the two pinned ones
- [ ] Trials, and their spans on Overview
- [ ] The daily look, the weekly review and the one weekly notification

**Decided**

- The conversation comes first and is released on its own, so that Ahmed can talk to the coach before it runs by itself.
- It starts with the model that reads entries. Trying others takes his key and his record, so he does that on his phone.
- What the coach is given says which levels are guesses, and which entries from old Ripple were never read. Otherwise it
  would take a food as not eaten in those months.

## Not in these milestones

Kept for when use shows the need: multi-day loads, fixed analysis functions, more Overview views, the Garmin stress
score, saved dishes, keeping voice recordings, merging two names for one food, unattended backup, emulator tests in CI,
custom lint rules, letting the reader see earlier entries ("same as yesterday"), a smaller APK.
