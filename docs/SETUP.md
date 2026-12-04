# Lifora setup

All steps work from a phone browser. Use **Chrome** and turn on **Desktop site** (⋮ menu → *Desktop site*)
if a GitHub settings page looks cut off.

## 1. Signing key secrets (do this once, now)

Android only installs an update over an existing app if both are signed with the **same key**.
Your release key was generated for you and is given to you separately (it is never stored in this repository).
GitHub needs two values from it, stored as **repository secrets**:

| Secret name | Value |
|---|---|
| `LIFORA_KEYSTORE_BASE64` | The long text block (the key file, base64-encoded) |
| `LIFORA_KEYSTORE_PASSWORD` | The password |

(Optional: `LIFORA_KEY_ALIAS`. Not needed; it defaults to `lifora`.)

Steps:

1. Open `https://github.com/canvahme-cell/lifora/settings/secrets/actions`
   (or: repository → **Settings** → **Secrets and variables** → **Actions**).
2. Tap **New repository secret**.
3. **Name:** `LIFORA_KEYSTORE_BASE64`. **Secret:** paste the whole long text block. Tap **Add secret**.
4. Tap **New repository secret** again.
5. **Name:** `LIFORA_KEYSTORE_PASSWORD`. **Secret:** paste the password. Tap **Add secret**.
6. Re-run the build: **Actions** → **Build Android APK** → **Run workflow** → branch `main` → **Run workflow**.
   The run summary should say *Signed with: release key*.

**Keep a private copy of the key file (`lifora-release.jks`) and its password**, for example in your Google Drive
and a password manager. GitHub never shows secrets again. If the key is lost, future versions cannot be installed
as updates: you would have to uninstall (and restore from backup) once.

If you installed an APK built **before** the secrets were added, uninstall it once before installing a
correctly signed build. In milestone 1A there is no important data to lose yet.

Signing certificate fingerprints (not secret; needed later for Google sign-in):

```
SHA-1:   FD:25:B1:1C:B5:76:D1:3A:41:79:AC:9D:FD:24:21:52:C7:71:6B:1D
SHA-256: 36:6F:F8:84:D8:E9:34:0A:77:FF:6B:DB:2C:83:73:E9:F2:D0:FA:79:29:6E:FD:AA:0A:65:8A:E6:D0:FF:90:2F
```

## 2. Supabase and Google Drive (milestone 1E)

Step-by-step instructions arrive with milestone 1E. You will create a free Supabase project, run the provided SQL,
create a Google Cloud OAuth client using the SHA-1 above, and add a few more secrets.

## 3. AI keys (Phase 2)

Entered inside the app (Settings → AI). They are never stored in GitHub.
