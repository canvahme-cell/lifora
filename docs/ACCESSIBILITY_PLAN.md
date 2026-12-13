# Lifora Accessibility plan (v0.36 →)

> **Prompt for a new session (copy it):**
> "Read all of `docs/ACCESSIBILITY_PLAN.md`, check the 'Progress' list, and carry on from the next step that is not done.
> After each step: run the full CI tests (`./gradlew --console=plain testDebugUnitTest :core:common:test :core:model:test assembleDebug`),
> update CHANGELOG and versionName, commit, push to `ccr-ce36ed2d-ron6w5`, start the release build (gh workflow dispatch),
> and give the download link. Do not ask again about anything this file already decides."

The user asked for every Accessibility feature (chat, 2026-12-13). Distribution is a GitHub APK (sideload).

## 0. Project rules (lessons from earlier phases)
- Branch `ccr-ce36ed2d-ron6w5`. Commit messages end with the Co-Authored-By / Claude-Session lines.
- **Before pushing, run exactly what CI runs:** `./gradlew --console=plain testDebugUnitTest :core:common:test :core:model:test`
  (every module, including `app`'s Robolectric tests), plus `assembleRelease` once a phase is done (R8 runs only there).
- Test rule `UiRulesTest`: never use a plain `IconButton` → `com.lifora.core.designsystem.component.ActionIcon(icon, description, onClick)`.
- Every new string in `values/strings.xml` **and** `values-bn/strings.xml`; escape `'` as `\'` (an unescaped one breaks the build).
- The app test DI is `app/src/test/kotlin/com/lifora/app/TestDatabaseModule.kt`: a new DAO must be added there too.
- `.gitignore` ignores `*.p12/*.jks`; test fixtures need an explicit `!path` exception.
- Release APK: `gh api -X POST repos/canvahme-cell/lifora/actions/workflows/android.yml/dispatches -f ref=ccr-ce36ed2d-ron6w5`,
  then wait for the run; the artifact can't be downloaded here (blob.core.windows.net is blocked) → give the user
  `https://github.com/canvahme-cell/lifora/actions/runs/<id>` (artifact `lifora-v<version>-build<n>`). Maven Central
  429 is transient: `.../actions/runs/<id>/rerun-failed-jobs`.
- Services that use Compose outside an Activity (IME, overlays) need their own Lifecycle/SavedState/ViewModelStore
  owners on the root view; **never move a DESTROYED lifecycle** (0.35.0 crashed on this) — call `super.onDestroy()` first.

## 1. Decisions (do not ask again)
- One `AccessibilityService` (`LiforaAccessibilityService`, app module), **off by default**. Each feature has its own
  switch (also off by default) on an in-app page **Settings → Accessibility** (also reachable from the clipboard settings).
- Before turning on: plain disclosure (what is read, what never: nothing leaves the phone, no logs; password fields,
  Lifora itself and banking apps' password screens are ignored).
- **Android 13+ "Restricted setting"** for sideloaded APKs: the page shows the steps (App info → ⋮ → Allow restricted
  settings) with a button to App info, then a button to Accessibility settings. Nothing tries to bypass it.
- No Play flavor now (sideload only). If Lifora goes to Play later: a `play` flavor without the service.
- The service listens only to the event types it needs; it keeps nothing but what each feature stores.
- Plan rule §10 "no clipboard via accessibility" is **revoked by the user** for this work.

## 2. Features
### Phase A (0.36.0)
1. **Clipboard: every copy saved.** Detect a copy (a click on a view whose text / description is the system "Copy"
   string or contains copy/কপি, or Android's "Copied" overlay), then open `ClipGrabActivity` quietly (source `auto`):
   it reads on focus, saves, closes. Accessibility services may start activities from the background. Android 12+
   still shows "pasted from your clipboard" (cannot be hidden).
2. **Paste without switching keyboards.** When an editable, non-password field in another app gets focus, a small 📋
   button (accessibility overlay window, no extra permission) shows by the field; tap → a small list of clips;
   tap a clip → `ACTION_SET_TEXT` inserts it at the cursor (fallback: copy + `ACTION_PASTE`). Hides on focus loss.
3. **Accessibility shortcut button** (nav bar / gesture): opens a small Lifora sheet: Quick capture, Voice, Save this
   page to Links (when a browser's address bar is on screen: Chrome/Brave/Edge `…:id/url_bar`, Firefox
   `org.mozilla.firefox:id/mozac_browser_toolbar_url_view`, Samsung `com.sec.android.app.sbrowser:id/location_bar_edit_text`),
   Summarize / translate this screen (Phase C).
4. **Focus mode, instant:** `TYPE_WINDOW_STATE_CHANGED` of a blocked app during focus → `FocusBlockActivity` at once
   (the UsageStats watcher stays as a fallback).
### Phase B (0.36.1)
5. **Prayer:** apps you choose are kept closed (or only reminded, by choice) during the phone-mode / jamaat window.
6. **Habits done by themselves:** a habit can name an app and minutes ("Quran app, 10 min"); time in that app today
   reaching it ticks the habit.
### Phase C (0.37.0)
7. **bKash / Nagad success screens** (`com.bKash.customerapp`, `com.konasl.nagad`): a screen with "successful/সফল" and
   an amount → its text goes to the Inbox once (deduplicated) with a notification "Add as expense?"; nothing is saved
   in Finance without you.
8. **AI on the screen, only when tapped** (shortcut sheet): visible text of the current app (never password fields,
   never Lifora) → your AI → summary or translation in a sheet.
9. **Vault fill where autofill fails:** on a password field, a 🔐 button; vault unlocked → matching logins
   (`SecretsRepository.autofillMatches`) → fills username + password with `ACTION_SET_TEXT`; locked → opens the Vault.

## 3. Progress
- [x] Phase A
- [x] Phase B
- [x] Phase C
All three phases shipped together as **0.36.0** (one release instead of three). Code: `app/.../access/`
(`LiforaAccessibilityService`, `A11yShortcutActivity`, `PastePanel`, `ComposeOwner`, `A11yEntry`),
`core/data/.../accessibility/` (`A11ySettings`, `A11yRules`, `AppTimeRules`, `AppTimeStore`, unit tested), and the page
`feature/settings/.../AccessibilityScreen.kt`. bKash/Nagad screen reading turns on window-content events only while
its switch is on.
