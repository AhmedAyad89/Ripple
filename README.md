# Ripple

A personal Android app that keeps eating, sleep, training and how each day felt in one place, shows it over time, and
has a coach to make sense of it with. Everything stays on the phone, with two exceptions: the Claude API reads entries
and is the coach, with the owner's own key, and dictation goes through the phone's speech service, which may go
online. It is not a medical device.

It replaces the first Ripple (`glucolens`) and installs beside it.

- [The build plan](docs/plan.md): five milestones and where we are.
- [Development](docs/development.md): testing, code habits and stack.
- [Architecture](docs/architecture.md): the parts and which may use which.
- [Rules](docs/rules.md): what must always hold.

## Build

You need JDK 21. `./scripts/setup-android-sdk.sh` installs the Android SDK pieces if you don't have them.

```bash
./gradlew check                       # format, tests and lint
./gradlew :app:recordRoborazziDebug   # draws the screens to app/build/outputs/roborazzi
./gradlew :app:assembleDebug          # a debug APK, installable beside the real app
```

## Signing

Every merge to `main` that changes code builds a signed APK and puts it on the Releases page; the build fails
if the signing key is missing. Whoever holds the key can build an "update" that installs over the app and
reads its data, so it was made by hand and is never committed. Keep a backup: without the key, updates stop installing.
This is how it was made:

```bash
keytool -genkeypair -v -keystore ripple-release.jks -alias ripple -keyalg RSA -keysize 4096 -validity 20000
base64 -w0 ripple-release.jks    # the value for RELEASE_KEYSTORE_BASE64 (on a Mac: base64 -i ripple-release.jks)
```

It lives in the repository's *Settings → Secrets and variables → Actions*, as `RELEASE_KEYSTORE_BASE64`,
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` (`ripple`) and `RELEASE_KEY_PASSWORD`.

## Fonts

Newsreader and Inter, both under the SIL Open Font License; the licences are in
`app/src/main/assets/licenses`.
