# Ripple

A personal Android app for one user: log food, symptoms, sleep and training, look at it over time, and talk
it through with a coach (Claude). Everything runs on the phone.

- **Start simple.** Build the least that works; add structure only when use shows the need.
- **This repository is public.** Never commit real health data, exports, photos or keys. Make test data up.

```bash
./scripts/setup-android-sdk.sh                        # first, in a cloud session
./gradlew spotlessApply                               # format
./gradlew :core:test :app:recordRoborazziDebug        # all tests; draws the screens
./gradlew :app:lintDebug
```

Read what your task needs:

- [docs/plan.md](docs/plan.md): what is open: the phone check, what to tune, what may come later.
- [docs/process.md](docs/process.md): how a milestone is built, reviewed and decided on. Before working on one.
- [docs/development.md](docs/development.md): testing, code habits, stack, pull requests. Before writing code.
- [docs/architecture.md](docs/architecture.md): the parts and which may use which. Before adding a file or package.
- [docs/rules.md](docs/rules.md): what must always hold. Before changing data, AI calls, the coach or anything the user sees.
- [Concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and [technical design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF): what the app is and how it works (Claude Docs).
- [Design canvas](https://claude.ai/artifact/WwDumMxPwLoeErTs958pYp): only for designing something new. How the app looks now is in the
  pictures the tests draw.
