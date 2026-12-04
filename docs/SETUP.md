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

## Coming next: Google sign-in and Google Drive
Needs a Google Cloud project (OAuth client for Android with package `com.lifora.app` and the release key SHA-1, and the
Drive API). The steps will be added here.
