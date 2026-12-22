# Development

Read this before writing code.

## Testing

The everyday commands are in [CLAUDE.md](../CLAUDE.md). To run one app test class:
`./gradlew :app:testDebugUnitTest --tests '*RippleScreenTest'`

CI runs format, tests and lint on every pull request. There is no emulator in cloud sessions (no KVM), so look at the
Roborazzi pictures in `app/build/outputs/roborazzi` instead. What only a phone can show, ask the user to check.

Test mostly end to end, through the real database with a recorded Claude reply. The day build is pure logic, so it
gets unit tests and example weeks with known answers. Screen pictures are for looking at and never fail a build.

Before and after a change to the reading prompt, have Claude read a few made-up entries and compare what it says. This
costs a few cents, and writes `app/build/reading-examples.md`:
`RIPPLE_CLAUDE_KEY=… ./gradlew :app:testDebugUnitTest --rerun --tests '*ReadingExamples'`

## Code

The parts, which may use which, and where a new file goes are in [architecture.md](architecture.md).

Let the types catch mistakes. Compiler warnings fail the build. Model each kind of entry as its own type, so a bowel
movement can't exist without its Bristol form. Give things that are easy to mix up their own type, as `RippleDay` does.

Delete code nothing uses, and trim what is copied from old Ripple.

Stack, added when first needed: Compose, Room 3 (`androidx.room3`), WorkManager, Hilt, Health Connect,
the Anthropic Java SDK. Tests use JUnit and Robolectric.

Old Ripple is the `AhmedAyad89/glucolens` repository. For milestone 3, copy its Health Connect and
Juggluco code and trim it to what is needed here; don't rebuild it from scratch.
It is private, so a thread must add it to its session first. This repository is public, so check copied code and
test data for personal data before committing.

Colours, type, corners and the card shadow come from the theme in `ui/Theme.kt`. Never write a colour or font size in
a screen. Build screens from the shared parts in `ui/parts` first; `PartsTest` draws them all, so add a new one there.

## The database

Room writes the schema of the current version to `app/schemas`; commit it. A version that has been merged is on a real
phone, so it never changes again. To change a table or a view, raise the version and add an `AutoMigration` to
`RippleDatabase`. Room works it out from the two schema files; only what it can't, such as filling a new column from
others, needs code. `MigrationTest` opens made-up records of older versions, so extend it to check what the change should
do.

## Pull requests

- One piece of work per branch and pull request, each leaving `main` usable.
- A pull request that changes a screen shows it: attach or describe the Roborazzi pictures, light and dark.
- Bump dependencies on purpose, in their own pull request.
- If the code has to differ from a design document, say so, so the document can be corrected.
