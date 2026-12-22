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

Done. Overview shows meals, symptoms, sleep, workouts and any glucose by day, week and month. Sleep and workouts come
from Garmin through Health Connect, glucose from Juggluco, and the old record from old Ripple's export, which was moved
over on 22 December 2026.

**Decided**, and still to do

- An HRV line in Overview only if Garmin turns out to write HRV to Health Connect.
- "Import from old Ripple" leaves Settings, with its code, once Ahmed has moved over and stopped using old Ripple. The old
  names and numbers stay with the entries. Don't import again months from now: the look-up pages would then call everything
  up to two months before that unread.
- Meals from more than two months before the move were never read, by Ahmed's own choice. Their words and photos are kept,
  so they can still be read later if he misses them.

**Phone check, for Ahmed**

About 10 minutes, a look the next morning, and an hour's wait if a sensor is worn. Tell Claude about anything that is not
as described.

1. **Dictate** a few sentences with a pause of about 10 seconds. Are all the words there after Done? Does the phone
   beep at the pause? Then its speech service ends there and Ripple starts it again, which can drop a word. Dictate
   again, press the power button and unlock: the green microphone dot must be gone, and the words still there.
2. **Compare.** Overview shows last night's sleep and the recent workouts, with the times Garmin Connect shows. Tap a
   day in the week, go back, tap "Month" and open three days: is a day easy to hit? Swipe between weeks: does one
   ever change when you only meant to scroll?
3. **Export everything**, which is also your backup, and tell Claude how big the zip is. If much of it is heart rate, that
   needs a smaller form. Keep the zip from old Ripple too.
4. **Glucose, only if a sensor is worn.** Switch on "Glucose sensor" in Ripple's Settings. In Juggluco tick app.ripple
   under Settings, Exchange data, Glucodata broadcast. Close Ripple for an hour: does Overview's day have that hour?
   If there are many gaps, Claude looks again at how to fetch missed readings.
5. **Next morning.** In Health Connect, may Ripple read in the background and see past data? How long after waking does the night appear? In Health Connect, does Garmin Connect write "Heart
   rate variability"? If not, there is no HRV to show.

## 4. Days and the long view

Done. Every day has levels for overall, gut, sleep and energy, tapped or guessed, also in the six-month zoom, and any
food, tag or symptom can be looked up. How well the guesses match is for use to show.

*Check on real use:* tune the rules against days tapped by hand, and the sleep numbers (in `core`, `DayBuild.kt`)
against a picture of Overview's month. They are a first guess, never tried on real nights; new ones reach every old day
too. Words on sleep written late in the evening, such as "can't fall asleep" at 23:40, count for the day that is ending,
and only after midnight for the coming morning: is that ever wrong? If Garmin hands over a night in pieces, one that ends
between midnight and 02:00 counts for the day before, so the morning after would wrongly look short.

**Decided by Ahmed**

- In Overview a swipe goes to the earlier or later day, week, month or half year, and lifting the finger never opens
  anything. A tap opens a day in a week. In a month and in six months it marks one, and a second tap opens it.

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

- [x] Show the Coach tab, which is hidden until it works
- [ ] Choose the coach's model by trying a few real questions
- [x] What it queries: a copy of the record with tables made for it, never the database itself
- [x] The conversation, with the read-only tools (`get_days`, `run_query`, web search)
- [x] `log_entry`, which passes on Ahmed's own words as a new entry
- [x] The setting that keeps glucose from the coach
- [x] A test that throws hostile queries at `run_query`: none may write
- [x] The notebook: notes with history, and the two pinned ones
- [x] Trials, and their spans on Overview
- [x] The levels of the days when the app was closed: they are built anew whenever the coach is given the record
- [x] The daily look, the weekly review and the one weekly notification

**Decided**

- The conversation comes first and is released on its own, so that Ahmed can talk to the coach before it runs by itself. It
  does nothing by itself until it has answered him once.
- It starts with the model that reads entries. Trying others takes his key and his record, so he does that on his phone.
- What the coach is given says which levels are guesses, and which entries from old Ripple were never read. Otherwise it
  would take a food as not eaten in those months.
- One switch in Settings, "Weekly note", turns off both what the coach does by itself: the review and the daily look.
- The daily look comes after 7:00, when the night is likely to have come in from the watch. That hour is a guess.

**Phone check, for Ahmed**

About 10 minutes, in the Coach tab, with your own record.

1. **Ask three real questions**, such as how your gut has been this month, what came before your bad days, and one you
   already know the answer to. Tap "What this rests on" under an answer: do the numbers fit what Overview shows?
2. **Leave the app** right after sending, and come back after a minute. Is the answer there?
3. **Tell it something you ate** and ask it to log that. Is it in Today, in your words?
4. **Tell it something about yourself**, such as what you take every morning. Is it in the Notebook, under "About me", and
   does it read right? Change a word there yourself, and look at the note's history.
5. **Talk about something you want to try**, and say yes to a trial. Is it above the conversation, in the Notebook and in
   Overview, and does the note say what it is compared with?
6. How long did an answer take, and what does Settings say Claude has cost? Each message was guessed at 10 to 20 cents.
7. **After a few mornings,** look in the Notebook. Did the coach add lines, and are they worth keeping? If it left a
   question in the conversation, was it a good one?
8. **The weekly note.** The first, about last week, comes within about three hours of the coach's first answer, or the
   next morning after 7:00, and then one every Monday. Is it worth reading? Tap "Notify me when the next one is ready"
   under it, and see next Monday whether the notification comes and opens the Coach tab.

## Not in these milestones

Kept for when use shows the need: multi-day loads, fixed analysis functions, more Overview views, the Garmin stress
score, saved dishes, keeping voice recordings, merging two names for one food, unattended backup, emulator tests in CI,
custom lint rules, letting the reader see earlier entries ("same as yesterday"), a smaller APK.
