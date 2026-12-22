# Build plan

Five milestones. Each one ends with an app that is useful on its own, and each is a few pull requests.
The order follows the technical design's build order. Tick a box in the pull request that finishes it.

What each part does is in the [concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and the
[technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF); this page only says what to build when.

## 1. Skeleton

**Done when** a merge to `main` puts a signed APK on the Releases page and it opens on the phone.

- [x] Project with `core` and `app`, the theme, the three tabs, the 02:00 day, CI
- [x] The signing key and its four secrets (see the README)
- [x] Database with the raw record: `entry`, `entry_photo`, `entry_edit`
- [x] The first shared parts: card, entry row, chip, segmented control, sheet

Checked on the phone: the APK installs, opens and updates over an older one.

## 2. Logging

**Done when** a day can be logged entirely in Ripple, offline too, and the data can be saved and restored.
Daily use starts here.

- [x] Today: the one input (text, photos, dictation), saved at once, and the day's entries
- [x] Settings with the Claude API key and this month's cost
- [x] The AI reading, in the background: meals, ingredients, foods with tags, symptoms; retry on failure
- [x] The check sheet and Entry detail: quick taps and corrections in words
- [x] The time in effect, in the `entry_now` view, which every reader of time uses
- [x] Earlier days: Overview shows one day's entries with arrows to the day before and after, nothing more yet
- [x] The bowel movement sheet and the "how was today" taps
- [x] Export everything to a zip, and restore from it, with a test that nothing changed on the way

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
- **Phone check:** dictate a few sentences with a pause of about 10 seconds. Are all the words there after Done? Does the
  phone beep at the pause? Then its speech service ends there and Ripple starts it again, which can drop a word.
  Then dictate, press the power button and unlock: the green microphone dot must be gone, and the words still there.

Checked on the phone by Ahmed on 22 December: everything on the phone check works, export and restore included.

## 3. Imports and Overview

**Done when** the last weeks can be seen on one screen: meals, symptoms, sleep, workouts and any glucose.

- [x] First, a `day` column on `entry_now`, in the first database migration, tested against `RippleDay`
- [x] A few made-up entries to re-run by hand, before the first change to the reading prompt (`ReadingExamples`)
- [x] Garmin sleep and workouts through Health Connect, listed in Overview's day. Steps, heart rate, resting heart
      rate and HRV are kept too, for later milestones
- [x] Overview by day, week and month. No HRV line yet: it is worth adding only if Garmin turns out to write HRV
- [x] Juggluco glucose, behind its switch. Only what Juggluco sends as it is measured: asking its web server for what
      was missed would be a second network connection, which the rules don't allow
- [x] The one-time import from old Ripple. Meals and notes of the last 2 months are read again. An older meal keeps its
      name, words and photos, but has no ingredients. Left behind: walks that old Ripple found in the steps, calories,
      nutrition figures, a workout's distance and heart rate figures, a night's title, the glucose trend, and which photo
      a note was about
- [ ] The old-Ripple release that exports the zip (in `AhmedAyad89/glucolens`)

**Decided**

- Reading Garmin data needs access in the background and to past data, not only to sleep and exercise. Without them
  Health Connect leaves records out and doesn't say so, and Ripple would take what is missing for good.
- Overview marks each day on which anything was logged, since an unread entry or a plain note leaves no other mark there.
- A day with only a nap has no night: Overview counts sleep of 3 hours or more, or a shorter one that is partly between
  00:00 and 06:00 and ends after 02:00, and adds naps to it.
- Overview shows all glucose in the record. The switch only decides whether new readings are taken in, so switching it
  off, or restoring on a new phone, hides nothing.
- Each glucose reading keeps its sensor's name. While two are worn, the day shows a line for each, and a day's range and
  mean count the readings of both.
- The band in the glucose drawing, 3.9 to 7.8 mmol/L, is old Ripple's default range and only helps to read the height.
  It isn't called a target, as on the canvas, since that would make it a score.
- The import from old Ripple can be repeated, to finish one that broke off or to add what was logged since. What is here
  already stays as it is, also if it was changed or deleted in old Ripple later: it is a move, not a sync.
- A name the user gave a meal in old Ripple holds as a rename. What old Ripple took for no food comes over as an entry,
  not as a meal.
- A note on a night in old Ripple becomes an entry at the end of that night, so that it is on the night's day.

- A night or workout that vanishes from Health Connect stays in Ripple, unless Health Connect reports it deleted or
  another record has taken its place. Losing a night is worse than keeping one too many.
- Glucose that Juggluco measured but didn't send stays missing. Glucose is optional, so a gap is no reason to loosen the
  rule about connections, unless the phone check shows many.
- Old meals without ingredients need no more work: old Ripple's first version is from 20 November 2026, so an import
  before 20 January leaves none out.
- "Import from old Ripple" leaves Settings, with its code, once Ahmed has moved over and stopped using old Ripple. The
  `reading` rows with the old numbers stay.
- Overview's line about the strongest symptoms shows only when some were left out. Not built yet.

**For Ahmed**

- Dictation sends what he says to the phone's speech service, which may use the internet, while the rules say that data
  goes only to the Claude API. Is that service allowed, or must speech stay on the phone? Assumed: allowed, as with the
  speech prompt before.

**Phone check, for Ahmed**

In this order, about 20 minutes and a look the next morning. Tell Claude about anything that is not as described.

1. **Publish old Ripple's update.** Open [the prepared
   release](https://github.com/AhmedAyad89/glucolens/releases/new?tag=v0.4.0&target=main&title=v0.4.0) and tap "Publish
   release". Its APK appears there some minutes later; go on meanwhile.
2. **Make a safety copy.** Install the [newest Ripple](https://github.com/AhmedAyad89/Ripple/releases/latest) over the
   one you have. In its Settings tap "Export everything", and note how big the zip is.
3. **Connect Garmin.** In Garmin Connect, turn on sharing with Health Connect. In Ripple's Settings tap Garmin and allow
   everything, past data and background access too. After a minute or so the row says when it last read.
4. **Compare.** Overview shows last night's sleep and the recent workouts, with the times Garmin Connect shows.
5. **Export again, before the next step.** Is the zip more than about 10 MB bigger? Then heart rate needs a smaller form.
6. **Move the old record over.** Install old Ripple's update over the old app. If Android refuses, **don't uninstall
   it**: that deletes the old record. In old Ripple's settings tap "Export for new Ripple", then in the new one "Import
   from old Ripple". Are the old meals and nights in Overview, with their photos? Keep that zip.
7. **Glucose, only if a sensor is worn.** Switch on "Glucose sensor" in Ripple's Settings. In Juggluco tick app.ripple
   under Settings, Exchange data, Glucodata broadcast. Close Ripple for an hour: does Overview's day have that hour?
8. **Next morning.** How long after waking does the night appear? In Health Connect, does Garmin Connect write "Heart
   rate variability"? If not, there is no HRV to show.

## 4. Days and the long view

**Done when** every day has levels that match how it felt, and any food can be looked up.

- [ ] The day build in `core`: levels for overall, gut, sleep and energy, rebuilt when something changes.
      An entry whose time is corrected to another day touches both days
- [ ] Tests for it: example weeks with known answers, and a few properties, such as "a tap always wins"
- [ ] Levels on Overview: solid for a tap, dashed for a guess, a gap for an unlogged day
- [ ] The six-month zoom
- [ ] Search, and a page for any food, tag or symptom

It can start before milestone 3's phone check is done: the day build is tested on made-up weeks. The rules for sleep are
settled only once real nights have come in.

*Check on real use:* tune the rules against days tapped by hand.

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
