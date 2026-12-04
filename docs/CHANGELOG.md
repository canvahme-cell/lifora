# Changelog

## Milestone 1A: Foundation skeleton (version 0.1.0)

### What was built
- **Project foundation:** multi-module Kotlin/Compose app, shared build conventions, GitHub Actions build that
  tests and produces a signed APK on every push to `main`.
- **Look and feel:** Material 3 with Lifora's teal theme, light / dark / follow-phone, optional wallpaper colors
  (Android 12+), the Hind Siliguri font for clean Bangla and English text.
- **Bangla and English:** every screen in both languages, switchable instantly in Settings; Bangla digits
  (automatic in Bangla, or always/never); lakh-crore grouping (১২,৩৪,৫৬৭); ৳ formatting.
- **Navigation:** bottom bar (Home · Finance · **+ Quick Capture** · Tasks · More) and an "All sections" screen.
  Sections from later milestones open a page that says which milestone builds them.
- **Welcome screen** on first start: choose the language, optionally protect the app with a PIN.
- **App lock:** 4–8 digit PIN (stored only as a salted hash), fingerprint/face unlock, lock again after a
  chosen time in the background, wait time after 5 wrong tries, change/turn off PIN (asks for the current PIN).
- **Privacy:** content hidden in the recent-apps screen and screenshots blocked (can be turned off);
  Android cloud backup disabled for app data.
- **Encrypted database:** SQLCipher with a random key protected by the Android Keystore. Every table already
  carries the fields needed for sync, sharing and Trash.
- **Quick Capture + Inbox (text):** capture a thought from any main screen; edit it or move it to Trash, with Undo.
- **Trash:** one Trash for all sections; restore or delete forever (with confirmation); items are removed
  automatically after 30 days.
- **Home dashboard:** greeting and date, Inbox count, recent items, and cards for cash, net worth and dues
  (filled from milestone 1B). Cards can be reordered (⚙ next to the search icon → arrows).
- **Crash report:** if the app ever crashes, the next start offers to share a technical report (no personal data).
- **Tests:** unit tests for IDs, number/Bangla formatting, money arithmetic, PIN hashing, lock timing and the trash
  timer; plus app smoke tests that click through every screen in English and Bangla.

### How to test on your phone
1. Install the APK (see README). Open Lifora. The Welcome screen appears.
2. Tap **বাংলা** / **English** and watch the screen switch language. Tap **Protect with a PIN**, choose a PIN, confirm it.
3. On Home, tap the big **+**. Type something and tap **Save to Inbox**. The Inbox card shows *1 waiting*.
4. **More → Inbox:** tap ⋮ on the item → **Edit**, then ⋮ → **Move to Trash** (try **Undo**).
5. **More → Trash:** restore the item, or delete it forever.
6. **More → Settings:** switch theme (Dark), digits, base currency; turn on fingerprint; set *Lock again after*.
7. Leave the app (Home button), wait longer than the lock time, come back: the lock screen appears.
   Try a wrong PIN, then the right one or your fingerprint.
8. Open the recent-apps screen: Lifora's content is hidden.
9. On Home, tap the sliders icon and move the cards up and down; tap ✓ to finish.

### Setup you must do
- Add the two signing secrets (`docs/SETUP.md` §1), then re-run the build and install that APK.
- Nothing else for 1A.

### Known limits
- Finance, Ledger, Tasks and other sections are placeholders until their milestones.
- Search, photos/files, voice and sync are not in 1A (see the plan).
- The app was tested on a simulated phone (Robolectric), not on a real device. Please report anything odd;
  the crash report button makes that easy.
