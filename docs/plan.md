# Plan

Ripple is built: logging, the imports, Overview, the levels of the days and the coach. What each part does is in the
[concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and the
[technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF). This page holds only what is open. Nothing new is
planned until Ahmed has used it for about two weeks.

## Phone check, for Ahmed

With the [newest Ripple](https://github.com/AhmedAyad89/Ripple/releases/latest). Tell Claude about anything that is not
as described.

**Today, about 20 minutes**

1. **Ask the coach** something you know the answer to, then something you don't. Leave the app right after sending the
   second, and come back after a minute. Are both answers there, and do the numbers fit Overview? Look at Settings before
   and after: what did they cost? If it could not answer, send Claude a screenshot.
2. **Tell the coach** what you take every morning, something you ate that it should log, and something you want to try for
   a while. Are they in the Notebook under "About me", in Today in your words, and in Overview as a trial?
3. **Look at Overview.** Do sleep and workouts match Garmin Connect, and the levels the days you remember? Swipe and tap
   through week, month and six months: does anything open or change that you didn't mean?
4. **Dictate** a few sentences with a pause of 10 seconds. Are all the words there? Dictate again and press the power
   button: the green microphone dot must go out.
5. **Switch on the weekly backup.** Make a folder in Download, such as "Ripple", and choose it in Settings under "Weekly
   backup". Does Settings say "Last backup" with today's date within a few minutes, and how big is the zip in the folder?
   To have it outside the phone too, switch on Documents in the phone's Google backup settings, and look the next day
   whether the zip is in Google Drive under "Android backups". Until it is, keep an export somewhere else yourself.

**The next mornings**

6. Is last night in Overview, and how long after waking? In Health Connect, does Garmin Connect write "Heart rate
   variability"?
7. **The first weekly note** comes within about three hours of the coach's first answer, or the next morning after 7:00.
   Is it worth reading? Tap "Notify me when the next one is ready", and see on Monday whether the notification comes. If
   you ever say no to it twice, the next tap should open the phone's notification settings.

**After a week or two**

8. **The second backup.** Look in the folder eight days after the first, best after a day on which you didn't open Ripple.
   Is there a second zip, and on which day was it made? That it works while Ripple is closed was never tried.
9. Are the lines the coach adds by itself worth what Settings says they cost? Send Claude a picture of Overview's month,
   to tune the sleep levels.

**Only if you wear a sensor:** switch on "Glucose sensor" in Settings, and in Juggluco tick app.ripple under Settings,
Exchange data, Glucodata broadcast. Close Ripple for an hour. Is that hour in Overview?

## To tune with use

- **The levels**, against days tapped by hand. The sleep numbers (in `core`, `DayBuild.kt`) are a first guess, never
  tried on real nights; new ones reach every old day too.
- **Odd nights.** Words on sleep written late in the evening count for the day that is ending, and only after midnight for
  the coming morning: is that ever wrong? If Garmin hands over a night in pieces, one that ends between midnight and 02:00
  counts for the day before, so the morning after would wrongly look short.
- **The coach**: its hour in the morning (7:00), and how often it adds a line or leaves a question.
- **Glucose:** if there are many gaps, look again at how to fetch missed readings.
- **The export:** if much of the zip is heart rate, that needs a smaller form.

- **The weekly backup:** Google Drive may keep every zip, also those that Ripple deletes from the folder. If they fill it
  up, the photos need to go in less often.

**Decided**

- The weekly backup keeps the last two. The record is never rewritten, so an older zip holds nothing that these don't;
  one that does hold more entries is kept as well.
- A backup that fails shows in Settings. After two weeks without one, Today says so in one quiet line, since the one
  notification a week belongs to the weekly note.
- The coach stays on the model that reads entries. If its answers disappoint, Claude makes a release with another; there is
  no way to switch in the app.

## Still to do

- An HRV line in Overview, only if Garmin turns out to write HRV to Health Connect.
- "Import from old Ripple" leaves Settings, with its code, once Ahmed has stopped using old Ripple. The old names and
  numbers stay with the entries. Don't import again months from now: the look-up pages would then call everything up to two
  months before that unread.

## Kept for when use shows the need

Reading the meals from more than two months before the move, which Ahmed chose to leave (their words and photos are kept),
multi-day loads, fixed analysis functions, more Overview views, the Garmin stress score, saved dishes, keeping voice
recordings, merging two names for one food, searching the notes, emulator tests in CI, custom lint rules,
letting the reader see earlier entries ("same as yesterday"), a smaller APK.
