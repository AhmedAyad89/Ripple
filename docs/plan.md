# Build plan

Five milestones. Each one ends with an app that is useful on its own, and each is a few pull requests.
The order follows the technical design's build order. Tick a box in the pull request that finishes it.

What each part does is in the [concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and the
[technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF); this page only says what to build when.

## 1. Skeleton

**Done when** a merge to `main` puts a signed APK on the Releases page and it opens on the phone.

- [x] Project with `core` and `app`, the theme, the three tabs, the 02:00 day, CI
- [ ] The signing key and its four secrets (Ahmed, see the README)
- [ ] Database with the raw record: `entry`, `entry_photo`, `entry_edit`
- [ ] The first shared parts: card, entry row, chip, segmented control, sheet

## 2. Logging

**Done when** a day can be logged entirely in Ripple, offline too, and the data can be saved and restored.
Daily use starts here.

- [ ] Today: the one input (text, photos, speech prompt), saved at once, and the day's entries
- [ ] Settings with the Claude API key and this month's cost
- [ ] The AI reading, in the background: meals, ingredients, foods with tags, symptoms; retry on failure
- [ ] The check sheet and Entry detail: quick taps and corrections in words
- [ ] The bowel movement sheet and the "how was today" taps
- [ ] Export everything to a zip, and restore from it, with a test that nothing changed on the way

*Check on real use:* are readings right often enough that correcting them is rare?

## 3. Imports and Overview

**Done when** the last weeks can be seen on one screen: meals, symptoms, sleep, workouts and, if on, glucose.

- [ ] Garmin sleep and workouts through Health Connect
- [ ] Overview by day, week and month
- [ ] Juggluco glucose, behind its switch
- [ ] A small old-Ripple release that exports a zip, and the one-time import here

*Find out on the phone:* does Garmin write HRV to Health Connect, and how soon after waking does sleep arrive?

## 4. Days and the long view

**Done when** every day has levels that match how it felt, and any food can be looked up.

- [ ] The day build in `core`: levels for overall, gut, sleep and energy, rebuilt when something changes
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
