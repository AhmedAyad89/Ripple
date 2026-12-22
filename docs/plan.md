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

- [x] Today: the one input (text, photos, speech prompt), saved at once, and the day's entries
- [x] Settings with the Claude API key and this month's cost
- [x] The AI reading, in the background: meals, ingredients, foods with tags, symptoms; retry on failure
- [x] The check sheet and Entry detail: quick taps and corrections in words
- [x] The time in effect, as the technical design's data model describes it: `time_tapped` on `entry`, typed time columns on
      `entry_edit`, and the `entry_now` view, which every reader of time uses, `Entries.on` first. Add these before Today
      lands, while version 1 of the database can still change
- [x] Earlier days: Overview shows one day's entries with arrows to the day before and after, nothing more yet
- [x] The bowel movement sheet and the "how was today" taps
- [x] Export everything to a zip, and restore from it, with a test that nothing changed on the way

*Check on real use:* are readings right often enough that correcting them is rare? Does the check sheet earn its place
beside Entry detail, and the mic beside the keyboard's own?

**Decided by Ahmed**

- One entry is one meal. Two meals are two entries; the app never splits one.
- Entry detail shows a food's tags. When there are many, they are collapsed.

**Decided**

- The AI may set an entry's time when the words clearly say when it happened ("that was yesterday evening"). It never
  sets a time in the future, so "onions back tomorrow" stays at now, and "bloated since lunch" fills the symptom's
  start and leaves the entry's time alone.
- A time Ahmed tapped, while composing or later, always beats words, even words added after it: his tap is certain, the
  AI's reading of a sentence is a guess. The AI's time looks like a guess until he taps it.
- Earlier days come forward from milestone 3 in their barest form. Without them, an entry disappears at 02:00 and can't be
  checked, corrected or retried the next morning.
- The Coach tab stays hidden until milestone 5, and Settings shows only what works: key, cost, export and restore. An empty
  tab or a dead switch in daily use is clutter. The app follows the phone's light or dark; no switch for it yet.
- The check sheet opens by itself only for a meal, and only if the reading arrives while he is still on Today and not
  writing something else. Otherwise the row just fills in. It and Entry detail share the same controls, built once.
- Quick taps are for meals. A symptom is corrected by its time or in words. A bowel movement or day tap is deleted and
  logged again. Any entry can be deleted from Entry detail, and tapping a chosen day level again clears it.
- A quick tap on a meal holds through every later reading, even one that follows newer words, for the same reason as a
  tapped time. To undo a tap he taps again.
- An unread entry says why in plain words: offline, no key yet, or the key was refused. Logging works before a key is set.
- Restore asks first, since it replaces what is on the phone. The export leaves the API key out, and Settings shows the
  date of the last export.
- An export is `photos/…` and then `ripple.db` in one zip. A restore unpacks and checks it beside the record, asks, and
  swaps it in when the app starts again, so a zip that is damaged, or a phone that switches off, costs nothing. The
  database keeps everything in one file (no write-ahead log) so that a copy of it is whole.
- An entry with a meal may also hold symptoms, since one sentence often says both. Tags are read-only and stay off the
  check sheet and Today, where they would read as a flag; "eaten out" is not a tag.
- Claude Opus 5.5 at low effort reads entries, as the technical design says. When its safety check declines one, the API
  passes it on to another model by itself, and the cost log counts both. Food tags come from a short list of suggestions
  in the prompt; Claude may add a label, and nothing in the code depends on the list.
- A time is picked as hours and minutes. One that has yet to come means the day before. The dialog names the day, with
  arrows to another.
- Tapping the chosen portion again takes it back to not known. That is a tap too, so later words such as "it was a large
  bowl" don't set it any more. A detail that is written but not added stays in its field.
- Overview opens on yesterday, because today has its own screen, and shows the day's taps as rows, which Today does not.
- A photo is kept at 1568 pixels on its long side, and the original is not kept in Ripple. Claude can see a little finer,
  but every photo is also carried in every export.
- Where the tables differ from the technical design, the code is right: `reading.title` names an entry that has no words,
  `meal.left_out` keeps "no garlic", and a food has no other names yet, since nothing merges two foods.
- The Claude library adds a lot to the size of the APK, because the build shrinks nothing. Kept simple until the size
  bothers someone.
- Nothing is taken out after the first look at the whole milestone. The mic, the check sheet and renaming a meal are the
  ones to watch in use.
- An entry that lands on another day leaves Today without a word, which looks as if it was lost: when an earlier day is
  picked while composing, or when the AI reads "yesterday evening". A passing message will say where it went, such as
  "Saved to yesterday". To do in the cleanup; it doesn't hold up daily use.
- The reader sees one entry at a time, so "same as yesterday" tells it nothing. That stays so until use shows the need,
  as with saved dishes.

**For Ahmed**

- **Does unattended backup come before the imports?** Until it exists, his own export is the only copy of the record.
  Assumed: no, he exports about once a week while he tries the app, and we decide after that.
- **After some weeks of use:** does he often want to tap how a day was on the morning after? Today only takes taps for
  today, and an earlier day's tap can be deleted but not set again. Assumed: rarely, and words will do ("yesterday was
  meh"). If often, the same taps go on Overview's day.

**Phone check**, about ten minutes, in this order. Tests can't cover these: they need a phone and a real key.

*Before:* install the newest APK from [Releases](https://github.com/AhmedAyad89/Ripple/releases), built after pull
request 12, or it has no export. For the key, sign in at [platform.claude.com](https://platform.claude.com/), buy a
little credit under [Billing](https://platform.claude.com/spending/billing) and leave auto-reload off, so that the credit
is the most it can cost. A Claude subscription does not pay for this by itself. Then make a key under
[API keys](https://platform.claude.com/keys/api-keys): linked to you, for one workspace and not "Organization", which
Ripple can't use. It is shown only once, so copy it straight away.

1. Settings, the round button on Today: paste the key. It should say *Set*, and still say so a few seconds later.
2. Photograph something you eat, add a few words, save, and stay on Today. Within about a minute a sheet shows what was
   understood. Tap its detail field: the keyboard must not cover it. Add a detail in words.
3. Log a feeling with the mic. Then log a bowel movement and tap how today was.
4. Turn on flight mode and log a meal with a photo from the gallery. The row says it is saved and not read yet. Turn
   flight mode off: it fills in by itself.
5. Start writing an entry, turn the phone, go to another app and come back. The words should still be there. Save it.
6. Open a meal from the list and tap the field near the bottom, *Such as "had a second bowl"*: the keyboard must not
   cover it.
7. Settings, *Export everything*: save to a folder that syncs off the phone. Check there that the zip has arrived.
8. Log "test after export". Then *Restore from an export*, pick that zip and check that the number of entries looks right
   before tapping *Replace*. Ripple should close and open again by itself; if it only closes, open it by hand. Right if
   the test entry is gone and everything else is there, photos and key too. Little is at risk: only what was logged after
   the export goes.
9. Settings shows what the readings cost.

If something fails, don't uninstall Ripple, because that deletes the record. Installing a newer version over it is safe.

## 3. Imports and Overview

**Done when** the last weeks can be seen on one screen: meals, symptoms, sleep, workouts and, if on, glucose.

- [ ] Garmin sleep and workouts through Health Connect
- [ ] Overview by day, week and month
- [ ] Juggluco glucose, behind its switch
- [ ] A small old-Ripple release that exports a zip, and the one-time import here. `Entries.save` marks every entry with
      words or photos as pending, so the import needs a way to save older ones unread: only the last 2 months are re-read

*Find out on the phone:* does Garmin write HRV to Health Connect, and how soon after waking does sleep arrive?

## 4. Days and the long view

**Done when** every day has levels that match how it felt, and any food can be looked up.

- [ ] The day build in `core`: levels for overall, gut, sleep and energy, rebuilt when something changes.
      An entry whose time is corrected to another day touches both days
- [ ] Tests for it: example weeks with known answers, and a few properties, such as "a tap always wins"
- [ ] Levels on Overview: solid for a tap, dashed for a guess, a gap for an unlogged day
- [ ] The six-month zoom
- [ ] Search, and a page for any food, tag or symptom

*Check on real use:* tune the rules against days tapped by hand.

## 5. Coach

**Done when** the coach has written a weekly note worth reading, and a trial has been started by talking to it.

- [ ] Choose the coach's model by trying a few real questions
- [ ] The conversation, with the read-only tools (`get_days`, `run_query`, web search)
- [ ] A test that throws hostile queries at `run_query`: none may write
- [ ] The notebook: notes with history, and the two pinned ones
- [ ] Trials, and their spans on Overview
- [ ] The daily look, the weekly review and the one weekly notification

## Not in these milestones

Kept for when use shows the need: multi-day loads, fixed analysis functions, more Overview views, the Garmin stress
score, saved dishes, in-app voice recording, merging two names for one food, unattended backup, emulator tests in CI,
custom lint rules.
