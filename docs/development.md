# Development

Read this before writing code.

## Testing

The everyday commands are in [CLAUDE.md](../CLAUDE.md). To run one app test class:
`./gradlew :app:testDebugUnitTest --tests '*RippleScreenTest'`

CI runs format, tests and lint on every pull request. There is no emulator in cloud sessions (no KVM), so
look at the Roborazzi pictures in `app/build/outputs/roborazzi` instead. What only a phone can show, ask the user to check.

Test mostly end to end, through the real database with a recorded Claude reply. The day build is pure logic, so it
gets unit tests and example weeks with known answers. Screen pictures are for looking at and never fail a build.

## Code

- `core`: plain Kotlin, no Android. The day, levels and the day build.
- `app`: everything else. Package `app.ripple`; screens in `app.ripple.ui`.

Which package may use which, as a habit rather than a check: `ui` uses `reading`, `imports` and `coach`; those use
`data`; `data` uses `core`. Never the other way round.

Let the types catch mistakes. Compiler warnings fail the build. Model each kind of entry as its own type, so a bowel
movement can't exist without its Bristol form. Give things that are easy to mix up their own type, as `RippleDay` does.

Delete code nothing uses, and trim what is copied from old Ripple.

Stack, added when first needed: Compose, Room 3 (`androidx.room3`), WorkManager, Hilt, Health Connect,
the Anthropic Java SDK. Tests use JUnit and Robolectric.

Old Ripple is the `AhmedAyad89/glucolens` repository. Copy from it (Health Connect, Juggluco, photos, the
meal request and its worker, the key store) and trim to what is needed here; don't rebuild it from scratch.

Colours and type come from the theme in `ui/Theme.kt`. Never write a colour or font size in a screen.

## Pull requests

- One piece of work per branch and pull request, each leaving `main` usable.
- A pull request that changes a screen shows it: attach or describe the Roborazzi pictures, light and dark.
- Bump dependencies on purpose, in their own pull request.
- If the code has to differ from a design document, say so, so the document can be corrected.
