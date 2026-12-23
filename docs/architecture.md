# Architecture

The broad picture: what the parts are, which may use which, and where new code goes. How it
all works is in the [technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF).

## The parts

Two Gradle modules. `core` is plain Kotlin. Everything else is a package of `app`, under `app.ripple`.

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
        days["<b>days</b><br/>builds the levels<br/>of the days"]
        reading["<b>reading</b><br/>has Claude read an entry<br/>and tag foods"]
        coach["<b>coach</b><br/>turns, tools,<br/>notebook, trials"]
    end
    claude["<b>claude</b><br/>the one Claude client:<br/>key, requests, cost log"]
    data["<b>data</b><br/>the database, photo files,<br/>the copy that the coach queries"]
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

An arrow means "may use". `ui` and `work` may also use `data` and `core` directly, `ui` also `claude`, and every
part may use `core`; those arrows are left out to keep the picture readable.

| Part | Holds |
| --- | --- |
| `core` | `RippleDay`, levels and axes, one type per kind of entry, what the AI read and how a tap corrects it, the day build. No Android, no database |
| `data` | The Room database, photo files, and the record as the coach is given it, with the copy that runs its queries |
| `claude` | The only code that talks to the network: the key store, one request for a JSON answer, a conversation in which Claude uses tools and searches the web, the `ai_call` cost log |
| `reading` | The requests and prompts that read an entry and tag a food added by tap, and turning the reply into `core` types |
| `backup` | Export everything to a zip, restore from it, and the weekly backup to a folder the user chose |
| `imports` | Health Connect, every few hours and when the app opens; the readings Juggluco sends; the one-time old-Ripple import |
| `days` | While the app is open, builds the levels of all days anew whenever the record changes, and stores what is different. The coach doesn't depend on it, since it may run while the app is closed: `Records` builds the levels it is given |
| `coach` | What the coach is told, its tools, answering what was said to it, and what it does by itself: the daily look and the weekly review |
| `work` | The WorkManager jobs and the notification: a few lines each, deciding when things run, not what they do. The coach's job runs every three hours, and `Rounds` in `coach` knows whether anything is due |
| `ui` | Screens and their view models, the theme, the shared parts. Composables hold no logic that a test would want to reach |

## Which may use which

A habit, not a check. A part may use the parts below it, never one above it.

1. `ui` and `work` may use everything below, except as in 3. `ui` may ask `work` to run a job now; `work` never uses `ui`.
2. `reading`, `imports`, `days`, `coach` and `backup` never use each other. What passes from one to the next goes through
   the record: `days` follows it while the app is open, and `coach` puts off what it does by itself, for about half an
   hour at most, while an entry of those days still waits to be read.
3. Only `reading`, `coach` and `ui` use `claude`: `ui` only to set and check the key. Nothing but `claude` opens a
   network connection.
4. `data` uses only `core`. `core` uses nothing.

Three things follow from these.

- **Room stays inside `data`.** Its row classes and annotations are not seen above it. `data` hands up `core`
  types where a type carries a rule (an entry, a day, a level) and plain values otherwise.
- **One way in for an entry.** Today and the coach's `log_entry` save through the same function in `data`,
  `Entries.save`. It writes the row, as pending when it holds words or photos to read and as ready otherwise (a bowel
  movement, a day tap), and wakes the catch-up job. The wake is handed to `data` when the app is wired up, so `data`
  knows nothing about WorkManager. Only the old-Ripple import has its own, `Entries.saveOld`, because those entries
  bring their own time, name and number, and most needn't be read. Name and number are kept with the entry, as part of the
  raw record; a second import knows it by the number.
- **The coach cannot write the record because it has no code that does.** `Records` in
  `data` takes the whole record out of the database, and `RecordCopy` puts it in a second one in memory, with tables made
  for the coach. Its queries run there, so there is nothing they could harm, and what is kept from the coach (glucose, if
  the user says so) is simply not in it. Its only writers are the notebook, trials, messages and that one save function.

The wiring (Hilt modules), `RippleApp` and `MainActivity` sit in the root package and may name anything.

## Tests, schemas and folders

Tests run the real parts over a real in-memory database. Only three things are swapped for fakes, each behind one
interface: the Claude client in `claude`, the Health Connect reader in `imports`, and the clock.

Tests mirror the packages. The build writes each database version's schema to `app/schemas`.
Create a folder when its first file is written, and split a package only when it is hard to find things in.

## Not now

More Gradle modules, checks that enforce the layering, a use-case layer between view models and the parts, an
event bus. The rules above are few enough to keep by hand; add a check if they get broken twice.
