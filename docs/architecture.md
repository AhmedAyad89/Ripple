# Architecture

The broad picture: what the parts are, which may use which, and where new code goes. What each part does
is in the [technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF); this page only says where it lives.

## The parts

Two Gradle modules, as now. `core` is plain Kotlin. Everything else is a package of `app`, under `app.ripple`.

```mermaid
flowchart TB
    subgraph top["Started by Android"]
        direction LR
        ui["<b>ui</b><br/>Today, Overview, Coach, Settings"]
        work["<b>work</b><br/>background jobs,<br/>the weekly notification"]
    end
    subgraph jobs["Each does one job, none uses another"]
        direction LR
        backup["<b>backup</b><br/>export and restore"]
        imports["<b>imports</b><br/>Health Connect, Juggluco,<br/>the old-Ripple zip"]
        days["<b>days</b><br/>rebuilds the days<br/>that were touched"]
        reading["<b>reading</b><br/>has Claude read an entry<br/>and tag foods"]
        coach["<b>coach</b><br/>turns, tools,<br/>notebook, trials"]
    end
    claude["<b>claude</b><br/>the one Claude client:<br/>key, requests, cost log"]
    data["<b>data</b><br/>the database, its views, photo files,<br/>the read-only query runner"]
    core["<b>core</b> (module)<br/>RippleDay, levels, the kinds of entry,<br/>the day build"]
    api(("Claude API"))

    top --> jobs
    backup --> data
    imports --> data
    days --> data
    reading --> data
    coach --> data
    reading --> claude
    coach --> claude
    claude --> data
    claude -. "the only network call" .-> api
    data --> core
```

An arrow means "may use". `ui` and `work` may also use `claude`, `data` and `core` directly, and every part may
use `core`; those arrows are left out to keep the picture readable.

| Part | Holds | Milestone |
| --- | --- | --- |
| `core` | `RippleDay`, levels and axes, one type per kind of entry, what the AI read and how a tap corrects it, the day build. No Android, no database | 1 |
| `data` | The Room database: tables, queries, the views Overview and the coach read, photo files, the read-only query runner | 1 |
| `claude` | The only code that talks to the network: the key store, the request, the `ai_call` cost log | 2 |
| `reading` | The requests and prompts that read an entry and tag a food added by tap, and turning the reply into `core` types | 2 |
| `backup` | Export everything to a zip, restore from it | 2 |
| `imports` | Health Connect, Juggluco, the one-time old-Ripple import | 3 |
| `days` | Loads a day's rows, calls the day build in `core`, stores the result | 4 |
| `coach` | The turn loop, the tools, the notebook, trials, the daily look and weekly review, their prompts | 5 |
| `work` | The WorkManager jobs and the notification. Decides when things run, not what they do | 2 |
| `ui` | Screens and their view models, the theme, the shared parts | 1 |

## Which may use which

A habit, not a check. A part may use the parts below it, never one above it.

1. `ui` and `work` may use everything below. `ui` may ask `work` to run a job now; `work` never uses `ui`.
2. `reading`, `imports`, `days`, `coach` and `backup` never use each other. When one must follow another
   (read, then build the day, then the daily look), `work` runs them in that order.
3. Only `reading` and `coach` use `claude`, and nothing else opens a network connection.
4. `data` uses only `core`. `core` uses nothing.

Three things follow from these.

- **Room stays inside `data`.** Its row classes and annotations are not seen above it. `data` hands up `core`
  types where a type carries a rule (an entry, a day, a level) and plain values otherwise.
- **One way in for an entry.** Today, the coach's `log_entry` and the old-Ripple import all save through the same
  function in `data`, `Entries.save`. It writes the row, as pending when it holds words or photos to read and as ready
  otherwise (a bowel movement, a day tap), and wakes the catch-up job. The wake is handed to
  `data` when the app is wired up, so `data` knows nothing about WorkManager.
- **The coach cannot write the record because it has no code that does.** Its queries go through the read-only
  runner in `data`. Its only writers are the notebook, trials, messages and that one save function.

The wiring (Hilt modules), `RippleApp` and `MainActivity` sit in the root package and may name anything.

## One entry, from tap to coach

```mermaid
flowchart LR
    A["Today<br/>save"] --> B[("entry<br/>pending, or ready<br/>if nothing to read")]
    B --> C["catch-up job"]
    C --> D["reading<br/>one Claude call"]
    D --> E[("reading, meal,<br/>food, symptom")]
    E --> F["days<br/>code only"]
    F --> G[("day")]
    G --> H["Overview"]
    G --> I["daily look<br/>one coach turn"]
    I --> J[("notes, trials,<br/>messages")]
```

1. **Save.** `ui` writes the entry through `data`. It is on Today at once. Nothing so far needs the network.
2. **Read.** The catch-up job hands each pending entry to `reading`, which makes one Claude call and stores the
   reply. No network, a busy API or a key that doesn't
   work: the entry stays pending and is tried again later. A reply that is no use: the entry is marked failed and can
   be retried by hand.
3. **Build.** The same job then has `days` rebuild every day that was touched. No AI call.
4. **Look.** Overview reads the rows and views straight from `data`. The coach is not involved.
5. **Coach.** Once a day the daily look runs as a coach turn and may add to its notebook.

A correction in words is the same path from step 2. A quick tap needs no reading: `Entries.correct` adds an
`entry_edit` and changes the rows by the rule in `core` (`Meal.with`), and the catch-up job tags the food if it is new, then rebuilds the day.

## Background jobs

All in `work`. Each is a few lines that call the parts in order.

| Job | Runs | Does | AI calls |
| --- | --- | --- | --- |
| Catch-up | When an entry is saved or corrected, and when the app opens | Reads pending entries, tags new foods added by tap, then rebuilds the days touched | One per entry read, one for the new foods together |
| Import | A few times a day, and when the app opens | Health Connect and Juggluco, then rebuilds the days touched | None |
| Daily look | Once a day, in the morning (guess), skipped when nothing new was logged | One coach turn | One turn |
| Weekly review | Once a week | One longer coach turn, then code posts the notification | One turn |

So there are three places an AI call can start: the catch-up job, a message on the Coach screen, and the two
coach jobs. All of them go through `claude`, which logs each one.

## Screens

Each screen is a composable and a view model. The view model watches queries in `data` and calls a part
(`reading`, `coach`) or `data` to change something. Composables hold no logic that a test would want to reach.

## Where tests cut in

Tests run the real parts over a real in-memory database. Only three things are swapped for fakes, and each is
one interface: the Claude client in `claude` (plays a recorded reply), the Health Connect and Juggluco readers
in `imports`, and the clock.

## Folders

```
core/src/main/kotlin/app/ripple/core/
    RippleDay.kt  Level.kt  Entry.kt  Reading.kt  Correction.kt    types
    daybuild/                           the rules for each axis

app/src/main/kotlin/app/ripple/
    RippleApp.kt  MainActivity.kt  Wiring.kt
    ui/
        Theme.kt  RippleScreen.kt       the theme, the tabs
        Screen.kt  Dates.kt  Speech.kt  a screen's title and scrolling, how dates are written, speaking
        parts/                          card, entry row, chip, button, segmented control, sheet
        entry/                          the entry list, Entry detail, and the taps it shares with the check sheet
        today/  overview/  coach/  settings/
    work/
    reading/  imports/  days/  coach/  backup/
    claude/
    data/
        RippleDatabase.kt               the database and its version
        EntryTables.kt  Entries.kt      the raw record's rows and queries; saving, correcting and watching entries
        ReadingTables.kt  Readings.kt   what the AI read: its rows; what waits to be read, storing a reply
        AiCalls.kt                      the cost log
        Photos.kt                       the photo files
        WholeRecord.kt                  the database as one file, for `backup`

app/schemas/                            the schema of each database version, written by the build

app/src/test/kotlin/app/ripple/         mirrors the packages above
app/src/test/resources/replies/         recorded Claude replies (made up, never real data)
```

Create a folder when its first file is written, not before. Split a package into sub-folders when it is hard
to find things in, not before.

## Not now

More Gradle modules, checks that enforce the layering, a use-case layer between view models and the parts, an
event bus. The rules above are few enough to keep by hand; add a check if they get broken twice.
