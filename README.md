# Lifora

An all-in-one personal life assistant for Android: money across several businesses, dues, projects, notes,
health records, prices, documents and people, in one private, offline-first app with an AI assistant.
Bangla and English.

- **Plan and decisions:** [`docs/PLAN.md`](docs/PLAN.md)
- **What each milestone added and how to test it:** [`docs/CHANGELOG.md`](docs/CHANGELOG.md)
- **One-time setup (signing key secrets, later Supabase and Google Drive):** [`docs/SETUP.md`](docs/SETUP.md)

## Getting the APK

Every push to `main` builds the app on GitHub Actions:

1. Open the repository's **Actions** tab and tap the latest **Build Android APK** run.
2. Scroll to **Artifacts** and download `lifora-v…-build…` (not the `-debug` or `-mapping` ones).
3. Unzip it and open the `.apk` to install. Allow installing from your browser or file manager if Android asks.

A newer build installs over the old one and keeps your data, as long as both were signed with the same key
(see `docs/SETUP.md`).

## Project layout

```
app/                Application, MainActivity, navigation shell, crash report dialog
core/common         IDs (UUID v7), number and Bangla digit formatting (pure Kotlin)
core/model          Domain models: settings, money, trash policy (pure Kotlin)
core/security       PIN hashing, Android Keystore encryption, database key
core/database       Room on SQLCipher (encrypted), entities, DAOs, schema history
core/data           Repositories, app lock logic, Trash, background workers
core/designsystem   Theme (light/dark), Hind Siliguri font, shared components
core/ui             Formatting for the UI, section list, placeholder screen, shared strings
feature/*           One module per screen area (home, inbox, more, settings, lock, ...)
build-logic/        Gradle convention plugins shared by all modules
```

## Building locally (optional)

Needs JDK 17+ and the Android SDK (`sdk.dir` in `local.properties`).

```bash
./gradlew testDebugUnitTest :core:common:test :core:model:test   # unit tests + app smoke tests
./gradlew assembleDebug                                           # APK in app/build/outputs/apk/debug
```

The app smoke tests (`app/src/test/.../AppSmokeTest*.kt`) start the app on a simulated phone with
Robolectric, walk through every screen in English and Bangla, and save screenshots to `app/build/screens/`.

Without the signing environment variables, release builds are signed with the local debug key.

## Licences

The Hind Siliguri font is under the SIL Open Font License (`core/designsystem/FONT_LICENSE_OFL.txt`).
