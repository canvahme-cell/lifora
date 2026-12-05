# Lifora cloud setup (Supabase)

Everything here is done once, from a phone browser.

## What is already done
- Supabase project: `lioerjcgnhovaegtkint` (Singapore).
- The app knows the project URL and the publishable key (`gradle.properties`). Both are public by design: the data is
  protected by row level security, so each signed-in user can only reach their own rows.

## GitHub repository secrets (Settings → Secrets and variables → Actions)
| Secret | Where it comes from |
|---|---|
| `SUPABASE_ACCESS_TOKEN` | Supabase → your avatar → Account → Access Tokens → Generate new token |
| `SUPABASE_DB_PASSWORD` | The database password chosen when the project was created |
| `SUPABASE_PROJECT_REF` | `lioerjcgnhovaegtkint` |

Never put these in the repository or in a chat.

## How the database is set up
- `supabase/migrations/*.sql` describes the database. The **Supabase database** workflow applies new migrations when they
  reach `main` (or run it by hand: GitHub → Actions → Supabase database → Run workflow).
- The **Keep Supabase awake** workflow calls a tiny function twice a week, so the free project is not paused.

## E-mail sign-in
By default Supabase asks new users to confirm their e-mail. After "Create account", open the e-mail and tap the link
(the page it opens may not load; that is fine, the account is confirmed), then sign in in the app.
To skip confirmation: Supabase → Authentication → Sign In / Providers → Email → turn off "Confirm email".

## How sync works
- The phone records every change (also permanent deletes) and sends it when online: every hour, and when the app is
  opened or closed. Changes from other phones come back the same way. If one item was changed on two phones, the later
  change wins.
- Secrets: items are encrypted on the phone; only the vault key wrapped by your master password (and by the recovery code)
  is stored, so the server can never read them. On a new phone, sign in first: the vault appears and opens with the
  same master password. The fingerprint unlock must be turned on again on each phone.
- Not synced: AI chats, search index, vault activity log, version history, and attachment files (files come with Google
  Drive, next step).

## Google sign-in and Google Drive backup
The app code is ready. Google only lets an app use sign-in and Drive after its owner registers it in a Google Cloud
project, so these steps are done once, in a browser, with your Google account (a phone browser works; tap "Desktop
site" if a page is cramped). Nothing here costs money.

1. Open https://console.cloud.google.com and create a project named **Lifora** (top bar → project picker → New project).
2. **Turn on the Drive API**: menu → APIs & Services → Library → search "Google Drive API" → Enable.
3. **Google Auth Platform** (menu → APIs & Services → OAuth consent screen → Get started):
   - App name `Lifora`, support e-mail = your Gmail; Audience **External**; contact e-mail = your Gmail; agree → Create.
   - **Audience** → Test users → Add users → your Gmail (and anyone else who will use the app). While the app is in
     "Testing" only these accounts can sign in, which is what we want for a personal app.
   - **Data access** → Add or remove scopes → tick `.../auth/drive.appdata` (or paste
     `https://www.googleapis.com/auth/drive.appdata`) → Update → Save.
4. **Clients → Create client → Android**:
   - Package name `com.lifora.app`
   - SHA-1 `FD:25:B1:1C:B5:76:D1:3A:41:79:AC:9D:FD:24:21:52:C7:71:6B:1D` (the release key used by GitHub Actions)
   - Create. Nothing to copy.
5. **Clients → Create client → Web application**:
   - Name `Lifora Supabase`
   - Authorized redirect URIs → Add → `https://lioerjcgnhovaegtkint.supabase.co/auth/v1/callback`
   - Create, then copy the **Client ID** (ends in `.apps.googleusercontent.com`) and the **Client secret**.
6. In GitHub → the lifora repository → Settings → Secrets and variables → Actions → New repository secret, add:
   - `GOOGLE_WEB_CLIENT_ID` = the Client ID from step 5
   - `GOOGLE_WEB_CLIENT_SECRET` = the Client secret from step 5
7. In GitHub → Actions, run **Supabase Google sign-in** (Run workflow) and then **Build Android APK** on `main`
   (or just wait: both run on the next push, and the Supabase one also runs daily). Install the new APK.

Then in Lifora: Settings → Account & sync → **Continue with Google**, and **Google Drive backup** → Connect →
set a backup password → Back up now.

Notes:
- The backup is one file, encrypted with your backup password before it leaves the phone (AES-256-GCM, key from
  PBKDF2-SHA256 with 600,000 rounds). It sits in Drive's hidden app folder, which only Lifora can read; it does not show
  in your Drive file list, but its size counts in your Drive storage. The newest 3 are kept; automatic backup runs
  weekly on Wi-Fi.
- Restore (on a new phone: install, open Settings → Account & sync → Google Drive backup → Connect → Restore) replaces
  everything on that phone and restarts the app. Afterwards sign in again to turn sync back on.
- Only the release APK works with Google (the debug APK has a different key). "Google is not set up" in the app means
  step 4 or 5 is missing or the SHA-1 does not match.
