# Ripple

A personal Android app for one user: log food, symptoms, sleep and training; look at it over time; talk
it through with a coach (Claude). Everything runs on the phone.

## Where things are decided

Read the part that covers your task before you build it. The documents are private Claude Docs; read
them with the Claude Docs connector, and the canvas with the artifact tools.

- [Concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk): what the app is, its five principles, the calm rules.
- [Technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF): tables, the day rules, the coach's tools and limits.
- [Design canvas](https://claude.ai/artifact/WwDumMxPwLoeErTs958pYp): page "Current design (21 Dec)" and the design system board. Other pages are history.
- [docs/plan.md](docs/plan.md): the milestones and what is done. Tick items in the pull request that finishes them.

If the code has to differ from a document, say so in the pull request, so the document can be corrected.

## How we work

- **Start simple.** Build the least that works, and add structure, settings, modules or tables only when
  use shows the need. Structure exists only where code must draw or count.
- One piece of work per branch and pull request, each leaving `main` usable.
- A pull request that changes a screen shows it: attach or describe the Roborazzi pictures, light and dark.
- Bump dependencies on purpose, in their own pull request.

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

## Rules that must hold

- **The raw record is never rewritten.** A correction is a new row. What the AI read and the computed days
  can always be rebuilt from it.
- **Never lose an entry.** It is saved before anything touches the network. Once the app is in daily use,
  every schema change has a tested migration; never use a destructive one.
- **A day runs from 02:00 to 02:00**, by the offset stored on the entry: use `RippleDay`, never a bare date.
  A night belongs to the morning it ends on. A day with nothing logged is a gap, never a fine day.
- **The user's hand beats a guess**, and the two look different: solid is the user's, dashed is the app's.
- **AI reads an entry once; code builds the days.** The day build makes no AI call.
- **The coach changes nothing in the record.** It writes only its notebook, trials and messages, and can pass
  on the user's own words as a new entry. Its queries run read-only.
- **Calm rules.** No warning, score or flag when food is logged. Neutral words: never "trigger", "suspect" or
  "culprit". No red. Never ask "any symptoms?". At most one notification a week.
- **Safety.** Never suggest self-testing a food that has caused hives, swelling or breathing trouble.

## Privacy

This repository is public. Never commit real entries, exports, photos, API keys, signing keys or anything about
the user's health; make test data up. The Claude API is the only place data may be sent.
