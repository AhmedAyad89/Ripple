# Development

Read this before writing code.

## Commands

```bash
./scripts/setup-android-sdk.sh        # first, in a cloud session: no SDK is preinstalled (about 30 s)
./gradlew spotlessApply               # format
./gradlew :core:test                  # fast tests
./gradlew :app:testDebugUnitTest --tests '*RippleScreenTest'   # one app test class
./gradlew :app:recordRoborazziDebug   # all app tests, and pictures in app/build/outputs/roborazzi
./gradlew :app:lintDebug
```

CI runs format, tests and lint on every pull request. There is no emulator in cloud sessions (no KVM), so
look at the Roborazzi pictures instead. What only a phone can show, ask the user to check.

## Code

- `core`: plain Kotlin, no Android. The day, levels and the day build.
- `app`: everything else. Package `app.ripple`; screens in `app.ripple.ui`.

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
