# Lifora — Implementation Plan

Status: **APPROVED on 2026-12-04.** Decisions are recorded in §12. Milestones 1A and 1B (plus the Secrets vault and the redesign) are built; see `docs/CHANGELOG.md`.

---

## 0. Summary

- **Stack:** native Android app in **Kotlin + Jetpack Compose (Material 3)**. Offline-first local database (**Room on encrypted SQLite/SQLCipher**) is the source of truth. **Supabase** handles auth, sync and server-side permissions. **Google Drive** stores files and encrypted backups.
- **Build:** GitHub Actions builds a debug APK on every push to `main` and uploads it as a downloadable artifact. A signed release job is ready to switch on later.
- **Approach:** the schema is built for sync, sharing, linking, trash and search from day one. Later phases add features without migrating core data.
- **Phase 1 is very large** (about 15 feature areas). I suggest splitting it into **five milestones (1A–1E)** that each produce an installable APK you can test (§10). This changes the order of delivery, not the scope.

---

## 1. Technology choices

| Concern | Choice | Why |
|---|---|---|
| Language/UI | Kotlin 2.x, Jetpack Compose, Material 3, dynamic color + custom brand theme, light/dark | Native, modern, best long-term Android support |
| Architecture | MVVM + unidirectional data flow, Kotlin Coroutines/Flow, Hilt dependency injection | Standard, testable |
| Navigation | Navigation Compose (type-safe routes), bottom bar + "More" screen | |
| Local DB | Room + **SQLCipher** (encrypted at rest), FTS4 tables for search | Offline-first, fast with years of data |
| Preferences | DataStore; secrets encrypted with **Android Keystore + Tink** | EncryptedSharedPreferences is deprecated |
| Background work | WorkManager (sync, backup, trash purge, reminders), AlarmManager for exact-time reminders/adhan | |
| Backend | **Supabase** (Postgres + Auth + RLS) via `supabase-kt` | Free tier, server-side permissions |
| Files | **Google Drive REST API** (Google sign-in, `drive.file` scope) | Your own storage |
| Charts | Vico (Compose charts) | |
| Images | Coil; CameraX (Phase 2) | |
| Rich text | Markdown storage + Compose rich-text editor | Portable, searchable, diff-able for version history |
| Prayer times | `adhan-kotlin` (offline calculation), `java.time.chrono.HijrahDate` + manual ±day adjustment | Fully offline |
| OCR | ML Kit for Latin text on-device; Bangla via Tesseract (`ben` model) or AI vision (see risks) | ML Kit has no Bengali script |
| Voice | Android `SpeechRecognizer` (bn-BD / en-US), audio recording via MediaRecorder | |
| AI | Own thin HTTP clients (Ktor) for Anthropic, Gemini and OpenAI behind one `AiProvider` interface | Pluggable, no heavy SDKs |
| Export | CSV/JSON (Phase 1 backup), PDF via `android.graphics.pdf`, XLSX via a lightweight writer (Phase 3) | |
| Testing | JUnit5 + Turbine for logic, Room in-memory tests, a few Compose UI smoke tests | |
| Fonts | Bundled **Noto Sans Bengali** + Inter/Roboto, so Bangla renders well on all devices | |

Min SDK 26 (Android 8.0), target the latest SDK.

---

## 2. Project structure (Gradle multi-module)

```
lifora/
├─ app/                      # Application, MainActivity, nav graph, DI wiring, widgets (P3)
├─ core/
│  ├─ common/                # Result types, dispatchers, date/money/number formatting (Bangla digits)
│  ├─ model/                 # Pure Kotlin domain models + finance calculators (unit-tested)
│  ├─ database/              # Room entities, DAOs, migrations, FTS, SQLCipher setup
│  ├─ data/                  # Repositories (single place that reads/writes + marks dirty + indexes search)
│  ├─ sync/                  # Supabase push/pull engine, conflict handling, WorkManager jobs
│  ├─ drive/                 # Google Drive files + encrypted backup/restore
│  ├─ security/              # App lock, biometric, Keystore/Tink, secure flag
│  ├─ designsystem/          # Theme, typography (Bangla), components, empty states
│  ├─ ui/                    # Shared screens: record picker, link sheet, attachment strip, filters
│  └─ ai/                    # (Phase 2) providers, tools, prompt building
├─ feature/
│  ├─ home, inbox, finance, ledger, pricebook, projects, tasks, notes,
│  ├─ health, vault, people, calendar, collections, search, assistant,
│  └─ settings, auth, onboarding
├─ supabase/
│  ├─ migrations/            # SQL: tables, RLS policies, triggers, ping RPC
│  └─ README.md
├─ .github/workflows/
│  ├─ android.yml            # build + unit tests + upload APK on push to main
│  └─ keepalive.yml          # scheduled ping to Supabase
└─ docs/ (PLAN.md, SETUP.md, ARCHITECTURE.md)
```

Each feature module depends only on `core:*`, so features stay independent and new sections are easy to add.

---

## 3. Data model

### 3.1 Conventions shared by every syncable table
| Column | Purpose |
|---|---|
| `id` TEXT (UUID v7, made on the device) | Works offline, no ID clashes across devices |
| `space_id` | Which space (personal or shared) owns the row; the basis of permissions |
| `created_at`, `updated_at` (epoch ms, set on the device) | Ordering, last-write-wins |
| `created_by` | User ID, for shared spaces and audit |
| `deleted_at` (nullable) | **Trash**: soft delete, restore within 30 days, then purged |
| `server_rev` (bigint, set by a server trigger) | Incremental pull cursor |
| `dirty` (local only) | Row waiting to be pushed |

**Money** is stored as `amount_minor: Long` (paisa/cents) plus `currency` (ISO code). There are no floating-point amounts anywhere. The base currency is BDT; `fx_rate` rows convert other currencies for totals.

### 3.2 Generic cross-cutting tables
- `link(from_type, from_id, to_type, to_id, label)` connects **any record to any record**. Backlinks are the same table queried in reverse.
- `tag`, `record_tag(entity_type, entity_id, tag_id)`
- `attachment(id, entity_type, entity_id, kind[photo|audio|pdf|file], mime, size, sha256, local_path, drive_file_id, upload_state, ocr_text, transcript)`
- `record_version(entity_type, entity_id, snapshot_json, created_at)`: version history for notes and records, written on each meaningful edit, with older versions trimmed.
- `search_index` (FTS4 virtual table): `entity_type, entity_id, title, body, tags, people, ocr, date, amount`. Repositories update it on every write, so search covers all sections, custom collections and OCR text.
- `reminder(entity_type, entity_id, fire_at, rule, channel)`: one reminder engine for dues, tasks, bills, medicine, expiries and warranty.

### 3.3 Finance
- `business_unit(name, color, icon, archived)`
- `account(name, type[cash|bkash|nagad|rocket|bank|card|other], currency, opening_balance_minor, opening_date, default_business_unit_id, archived)`
- `category(name, kind[income|expense], parent_id, icon, color, sort)`: hierarchical, with a seeded default tree that you can edit.
- `income_source(name, business_unit_id?)`
- `txn` (transaction):
  - `type`: `INCOME | EXPENSE | TRANSFER_ACCOUNT | TRANSFER_BUSINESS | LOAN_GIVEN | LOAN_TAKEN | REPAYMENT_RECEIVED | REPAYMENT_PAID | ADJUSTMENT`
  - `amount_minor, currency, occurred_at`
  - `account_id` (from/into), `to_account_id` (transfers)
  - `business_unit_id`, `to_business_unit_id` (business transfers, e.g. owner draw/investment)
  - `category_id, income_source_id, person_id, description, location`
  - `due_id, due_payment_id, bill_id` (system links); everything else goes through `link`
  - Loan and repayment types **change account balances but are excluded from income/expense and profit reports**. "Gave Rahim 5000" lowers cash without counting as spending.
- `due` (ledger): `person_id, business_unit_id, direction[RECEIVABLE|PAYABLE], principal_minor, currency, given_at, due_at, reason, notes, status, origin_txn_id`
- `due_payment(due_id, amount_minor, paid_at, account_id, txn_id)`: **remaining = principal − Σ payments**. It is always computed, never stored.
- `budget(category_id?, business_unit_id?, period, amount_minor, alert_pct)` (Phase 3)
- `asset(name, kind[gold|silver|stock|property|vehicle|device|other], purchase_date, purchase_price, current_value, value_updated_at, warranty_end, weight_grams?, karat?)` (the table is created in Phase 1 because it is used in net worth; the full UI comes in Phase 3)
- `recurring_bill(name, amount, account_id, business_unit_id, category_id, rrule, next_due_at)` (Phase 3)

**Calculations** live in pure Kotlin in `core:model`, with unit tests:
- Account balance = opening + inflows (income, transfer-in, loan taken, repayment received) − outflows (expense, transfer-out, loan given, repayment paid).
- Business unit cash position, profit = income − expense per business per period.
- Total cash across all accounts (converted to base currency).
- **Net worth** = Σ account balances + Σ receivable remaining + Σ asset values − Σ payable remaining.
- Per-person running balance (overall and per business).
- Unit price normalization (g→kg, ml→L, pieces).
- Zakat (Phase 3) from the same numbers.

Balances are computed with indexed SQL aggregate queries, not stored, so they never drift. If they get slow with very large data, I will add a monthly snapshot cache.

### 3.4 Price Book
- `product(name, brand, variant, size_value, size_unit, category_id, barcode, photo)`, with a normalized name used for duplicate suggestions while typing
- `place(name, area, city, type[offline|online], url, lat, lng)`
- `price_obs(product_id, place_id, price_minor, quantity, unit, unit_price_minor (computed), observed_at, source[purchased|checked|quoted], txn_id, notes)`
- `shopping_list`, `shopping_item(product_id, qty, checked)`
- The purchase flow writes `price_obs` + `txn` + `link` in **one database transaction**.

### 3.5 Projects, tasks, notes
- `project(name, description, status[IDEA|PLANNING|IN_PROGRESS|ON_HOLD|DONE], business_unit_id, goal_id, start, end, cover, budget_minor)`
- `idea(text, project_id?, converted_task_id?)`
- `task(title, notes, parent_id (sub-tasks), project_id, priority, due_at, rrule, status, kanban_column, completed_at)`
- `checklist_item(owner_type, owner_id, text, done, sort)`
- `note(title, body_md, folder_id, color, pinned, kind[note|journal|activity], mood, journal_date)`, `folder`
- `activity_event`: project timeline feed (generated from links, changes and status updates)
- `goal(name, target, progress_mode, progress_pct)`, `habit`, `habit_log` (Phase 3)

### 3.6 Health, Vault, People
- `health_profile(person_id, blood_group, allergies, notes)`, one per family member
- `health_record(profile_id, date, problem, symptoms, diagnosis, doctor, hospital, outcome, notes, cost_txn_id)`
- `medicine(health_record_id, name, dose, frequency, start, end, reminder_enabled)`
- `lab_test(health_record_id, name, result, unit, ref_range, date)`
- `vault_doc(title, doc_type, number_masked, issued_at, expires_at, renew_remind_days, notes)`
- `person(name, relationship, phones, email, address, notes, photo, is_family)`

### 3.7 Custom Collections
- `collection_def(name, icon, color, default_view, date_field_id, creates_txn_template)`
- `field_def(collection_id, key, label, type[text|number|money|date|select|multiselect|checkbox|person|business|file|location|rating], options_json, required, sort)`
- `collection_record(collection_id, values_json)`, plus generated `search_index` rows and `link` rows for person/business fields, so custom data is searchable, linkable, synced and readable by the AI exactly like built-in sections.
- A collection can be set up to create a linked transaction (for example, Fish Shipments → amount = kg × rate, business = the record's business field).

### 3.8 Spaces and roles (schema in Phase 1, sharing UI in Phase 3)
- `space(name, owner_id, personal bool)`, `space_member(space_id, user_id, role[OWNER|ADMIN|MEMBER|VIEWER])`
- `space_grant(space_id, member_id, scope_type[business_unit|section|collection], scope_id, can_read, can_create, can_edit)`
- In Phase 1 everything sits in your personal space. Because every row already has `space_id`, sharing later needs no data migration.

---

## 4. Sync design (Supabase)

1. **Local first:** every write goes to Room immediately and sets `dirty = 1`. The UI never waits for the network.
2. **Push:** a WorkManager job (on change with debounce, on app start, every 15 minutes when online) upserts dirty rows table by table in dependency order, then clears `dirty`.
3. **Server:** Postgres mirrors the local tables. A trigger assigns `server_rev` from a global sequence and sets `updated_by`. **RLS** allows a row only if the user is a member of its `space_id` with the right role and grant.
4. **Pull:** for each table, `select * where server_rev > :cursor order by server_rev limit 500`, then merge locally.
5. **Conflicts:** last-write-wins by `updated_at` per row. The losing version of a **note or record is saved into `record_version`** so nothing is lost. Ledger payments and transactions are separate rows, so two devices adding payments never collide.
6. **Deletes** sync as `deleted_at` (tombstones). A purge job removes them after 30 days on both sides.
7. **Attachments** sync separately: the file goes to Drive and the row stores `drive_file_id`. Other devices download on demand and cache the file.
8. **Keep-alive:** a scheduled GitHub Actions workflow (every 3 days) calls a tiny `ping()` RPC with the anon key stored as a repository secret. Normal app syncs also count as activity.

Auth: email/password + Google sign-in (Android Credential Manager → Supabase `signInWithIdToken`). The app also works **without signing in**: local-only mode, with sync switched on later.

---

## 5. Google Drive (files and backup)

- Google sign-in with the `drive.file` scope. A visible **"Lifora"** folder in your Drive with `attachments/` and `backups/` subfolders (see open question Q3).
- Attachments upload in the background over Wi-Fi or any network (configurable), with retry. A local thumbnail cache keeps the app fast offline.
- **Backup:** all tables are exported to JSON, zipped, and **encrypted with AES-256-GCM using a key derived from a backup password you choose** (PBKDF2/Argon2). This lets you restore on a new phone even without Supabase. Automatic daily or weekly backups (configurable) plus a manual button. The last N backups are kept.
- **Restore:** pick a backup, enter the password, preview counts, then replace or merge.
- **Export:** JSON (everything), CSV per table, and PDF reports (Phase 3).

---

## 6. Security

- App lock with PIN (hashed with a salt) + fingerprint/face (BiometricPrompt), auto-lock timeout, `FLAG_SECURE` to hide content in recent apps and screenshots (toggle).
- **Vault** asks for biometric again each time it opens.
- Database encrypted with SQLCipher. The DB key is generated randomly and wrapped by an Android Keystore key.
- AI API keys and tokens are encrypted with Tink/Keystore, never synced in plain text, and never logged.
- No secrets in the repo: Supabase URL/anon key and the Google OAuth client ID are injected at build time from **GitHub Actions secrets** through `BuildConfig` (the anon key is public by design; RLS protects the data).
- Sensitive vault numbers (such as NID) can be shown masked.

---

## 7. UI/UX plan

- **Bottom navigation (5):** Home · Finance · Quick Capture (center, large) · Tasks · More.
  - Ledger is a tab inside Finance (Transactions · Ledger · Reports · Accounts).
  - **More** is a grid of Projects, Notes & Journal, Health, Price Book, Vault, People, Calendar, Collections, Assistant, Trash, Settings. You can pin favourites from More to the bottom bar.
- Global **search** icon in the top bar of every main screen. A floating Assistant button arrives in Phase 2.
- **Quick Capture sheet:** text, voice, camera and file in Phase 1 (saves to Inbox as a raw capture with manual "convert to…"). AI classification comes in Phase 2.
- **Fast entry for money:** a large numeric keypad first, then chips for recent account, business and category (remembers the last used). Target: an expense in **under 5 seconds and 3 taps**.
- Every list has filter, sort and search, plus an **empty state** that explains what to do with a primary action button.
- **Record detail** shows a common footer on every type: Links/Backlinks, Attachments, Tags, History, Delete (to Trash).
- **Dashboard:** reorderable cards (drag handle in edit mode): Today's tasks, Upcoming dues and bills, Total cash, Net worth, Recent items, and later Prayer times, Habits and AI briefing.
- **Language:** per-app locale (Bangla/English) switchable instantly in Settings. All strings live in `values/` and `values-bn/`. A Bangla numerals toggle and ৳ formatting with Indian/Bangladeshi digit grouping (১,২৩,৪৫৬).
- Accessibility: respects system font size, minimum 48dp touch targets, content descriptions.

---

## 8. AI design (Phase 2)

- `AiProvider` interface with implementations `AnthropicProvider`, `GeminiProvider` and `OpenAiProvider`. Each supports chat, streaming, tool calling and vision, plus web search where the provider offers it.
- The model list comes from each provider's own "list models" endpoint, so new models show up without app updates. You pick the default provider and model. On failure, a "Retry with…" chip offers the other configured providers.
- **Grounding on your data (RAG):** the AI gets tools that run **locally on the phone**: `search_records(query, filters)`, `get_record(id)`, `finance_summary(...)`, `ledger_summary(...)`, `price_lookup(...)`. Answers cite the records used, shown as tappable chips that open them. Only the records the tools return leave the device.
- **Meaning-based search:** optional embeddings (Gemini/OpenAI embedding APIs) stored locally. Without an embeddings provider it falls back to FTS + AI query expansion (for example "fever" → জ্বর, paracetamol, Napa).
- **Proposal/confirm pattern:** the AI never writes directly. It returns a structured *proposal* (such as a Ledger due + reminder) shown as an editable card, and you tap Confirm.
- Quick Capture parsing, receipt → transaction + price entries, web clipper, daily briefing (morning notification) and weekly review (Friday/Saturday, configurable).
- Health answers always carry a fixed "Not medical advice; consult a doctor" banner.
- A usage counter per provider (tokens and requests from API responses). The app works fully with no keys set.

---

## 9. CI/CD (GitHub Actions)

`android.yml` on push to `main` (and on PRs):
1. Set up JDK 17 and the Gradle cache.
2. Write `local.properties`/BuildConfig values from secrets (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `GOOGLE_WEB_CLIENT_ID`). The build still succeeds without them; those features just show "not configured".
3. **Decode a fixed debug keystore from a secret (`DEBUG_KEYSTORE_BASE64`).** This is important: Google sign-in is tied to the signing certificate's SHA-1. If CI generated a new debug key each run, Google sign-in would break and each APK could not install over the previous one.
4. `./gradlew testDebugUnitTest assembleDebug`
5. Upload `lifora-debug-<version>-<sha>.apk` as an artifact. You download it from the Actions run page on your phone.
6. A prepared but disabled `release` job: signed AAB/APK from a `RELEASE_KEYSTORE_BASE64` secret.

Version code = GitHub run number, so each new APK installs over the old one and keeps your data.

---

## 10. Phases and milestones

Each milestone ends with: a green CI build, a downloadable APK, a short "What was built / How to test on your phone / Setup you must do" note in `docs/CHANGELOG.md`.

### Phase 1 — Foundation

**1A — Skeleton (first APK)**
Project modules, CI APK build, theme (light/dark), Bangla/English switching, fonts, navigation shell (bottom bar + More), Settings (language, theme, currency, number style), app lock (PIN + biometric, timeout, secure screen), encrypted database with migrations, Trash infrastructure, empty states.
*Test:* install, set PIN, switch language/theme, lock/unlock.

**1B — Money core (the most important)**
Business Units, Accounts (opening balances), Categories (seeded tree, editable), Income sources, Transactions (all types, fast-entry screen, filters/sort/search), Ledger (dues, partial payments → auto transaction, remaining, overdue highlighting, per-person/per-business balance), basic due reminders, Reports (period, business, account, category; profit per business; total cash; net worth; trend, pie and business comparison charts), People (basic), Dashboard cards for cash, net worth, dues. **Unit tests** for balances, net worth, ledger remaining, unit price.
*Test:* create businesses and accounts, record the four example transactions from the brief, give and partially collect a loan, check reports.

**1C — Connections, Price Book, Search** ✅ (built together with 1D in version 0.4.0)
Universal links/backlinks, tags, attachments (camera/gallery/file, stored locally for now), Price Book (products with duplicate suggestions, places, observations, unit price, product page with stats and history chart, "you paid less before" notice, shopping list, purchase = price + expense in one flow), global search (FTS across all sections with filters), version history, full People page.
*Test:* record a purchase, compare prices across places/cities, search for it.

**1D — Life sections** ✅ (version 0.4.0)
Projects (status, ideas → tasks, checklists, timeline, budget vs spending), Tasks & Planner (sub-tasks, priority, recurrence, Today/Upcoming/Overdue, Kanban), Notes & Journal (rich text, folders, pin, color, mood, On This Day, activity log), Health (profiles, records, medicines, tests, timeline, linked costs), Vault (documents, expiry reminders, biometric re-lock), Custom Collections (field builder, list/table/cards views, linked transactions), Inbox (manual capture → convert).
*Test:* walk through each section; build a "Fish Shipments" collection.

**1F — Finance & People V2** ✅ (version 0.5.0, see docs/FINANCE_PEOPLE_V2_PLAN.md)

**1G — Finance polish** ✅ (0.6.0: payment edit, filters, recurring bills, budgets, comparison, rate history)

**1H — Autofill + encrypted vault backup** ✅ (0.6.0)

**1E — Cloud** ✅ part 2 code (0.9.0: Google sign-in, encrypted Drive backup/restore; needs the Google Cloud setup) ✅ part 1 (0.7.0: e-mail account, sync with row level security, end-to-end vault sync, JSON export, keep-alive). Part 2: Google sign-in, Drive files and encrypted Drive backup
Supabase schema + RLS migrations, sign-in (email + Google), sync engine (push/pull, conflicts, tombstones), sync status UI, Google Drive attachments upload/download, encrypted Drive backup (auto + manual) and restore, JSON/CSV export, keep-alive workflow, `docs/SETUP.md` with step-by-step setup.
*Test:* sign in on two devices (or reinstall), see data sync; back up, wipe, restore.

### Phase 2 — Intelligence
2A ✅ (0.6.0) AI provider settings (encrypted keys, model picker, usage counter) + Assistant chat with local tools, citations and save-answer-as-record.
2B ✅ (0.8.0, voice notes with audio still to do) Quick Capture AI classification → proposals in the Inbox; Bangla/English voice input + voice notes with transcripts.
2C ✅ (0.8.0, semantic search still to do) OCR on attachments (searchable), receipt scanning → transaction + price entries, web clipper via the share target, semantic search.
2D ✅ (0.8.0) Daily briefing and weekly review notifications.

### Phase 3 — Automation and extras
3A ✅ (0.6.0) Unified calendar, reminders polish, recurring bills (mark paid → transaction), medicine reminders, habits + heat-map, goals.
3B ✅ (0.8.0, places/meetings modes still to do) Prayer times (location, method, madhab, adhan, Hijri, sehri/iftar) + Smart Phone Modes (DND/silent/vibrate around prayers, meetings, time ranges, places; restores the previous mode; guided permission).
3C ✅ (0.8.0) bKash/Nagad/Rocket/bank notification capture (NotificationListenerService → proposal, never silent), budgets + alerts, zakat calculator, assets & warranty UI.
3D ✅ (0.8.0) Home-screen widgets (quick expense, quick note, today summary), Android share target polish, PDF/Excel export.
3E Shared Spaces and roles (invites, per-business/section grants, RLS enforcement, member UI).

---

## 11. Risks and how I handle them

| Risk | Impact | Mitigation |
|---|---|---|
| Phase 1 size | Long wait for a useful app | Milestones 1A–1E, each an APK; money first (1B) |
| Debug APK signing key changes per CI run | Google sign-in breaks, APK won't update in place | Stable keystore stored in a GitHub secret (I will give you a one-time setup that works from the phone) |
| **No Bengali OCR in ML Kit** | Bangla text in photos not searchable on-device | English/Latin via ML Kit; Bangla via bundled Tesseract `ben` model (about 10–15 MB more APK size) **or** AI vision when a key is set (Q5) |
| Bangla voice typing quality/offline | Depends on the Google speech service on the phone | Use the system recognizer with `bn-BD`; guide you to download the offline Bangla pack |
| SQLite FTS tokenizing Bangla (combining vowel signs) | Some Bangla searches could miss | `unicode61` tokenizer with `remove_diacritics=0` + prefix search + LIKE fallback; tested with real Bangla samples |
| Supabase free tier pauses after about 7 days idle; 500 MB DB limit | Sync stops | Keep-alive workflow; files live in Drive, not the DB; text data stays far below 500 MB |
| Shared-space members can't open files in *your* Drive | Attachments in shared spaces | Phase 3 decision: share the Drive files with members or use Supabase Storage for shared spaces only |
| Notification capture/DND automation are sensitive permissions | Google Play may restrict them | Fine for a sideloaded APK; for Play, a separate "lite" flavor can be made later |
| Bank SMS/notification formats vary | Wrong parsing | Template-based parsers + AI fallback; always a confirm card, never a silent save |
| Sync conflicts | Lost edits | Per-row LWW + losing version kept in history; money entries are append-style rows |
| Phone-only workflow | You can't run Android Studio | Everything goes through GitHub Actions; I verify builds there before telling you to test |

---

## 12. Decisions (approved 2026-12-04)

1. **Native Kotlin + Jetpack Compose.**
2. **Phase 1 is delivered as milestones 1A → 1E**, each with its own APK.
3. **Google Drive:** a visible **"Lifora"** folder in your Drive (`drive.file` scope).
4. **Sync security:** login + server-side permissions (RLS). In addition, **Vault files are encrypted on the phone before upload** (AES-256-GCM, key kept in the Android Keystore and included in the password-protected backup so a restore can open them).
5. **OCR:** on-device ML Kit for English/Latin text (works offline); **AI vision for Bangla** text when an AI key is set (Phase 2). No Tesseract, so the APK stays smaller.
6. **No sign-in required.** The app works fully offline and local-only; sync is optional.
7. **Base currency BDT**, other currencies converted with exchange rates you enter manually.

Small changes made while building 1A (no change to scope):
- A minimal **Inbox + Quick Capture (text only)** was built in 1A instead of 1D. It exercises the encrypted database, Trash and empty states end to end and gives you something real to test. AI filing is still Phase 2.
- **Signing:** one release key signs both the release and debug APKs, so either installs over the other. The key alias defaults to `lifora`, so only two GitHub secrets are needed.
- The APK contains only ARM native libraries (all real phones), which keeps it about 10 MB smaller.

Additions approved later:
- **Redesign "Frosted Pastel"** (design 02 of 10) before 1B. See `docs/REDESIGN_AND_SECRETS_PLAN.md`.
- **Secrets vault** section (built with 1B): encrypted on the phone with a separate master password. Its sync (always end-to-end
  encrypted) arrives with 1E; Android autofill and encrypted attachments later. Open questions: sync on/off, autofill wanted?
- Builds: several sections are implemented and verified locally, then pushed once, to save CI time.

## 13. Setup you will need to do (step-by-step guides come in `docs/SETUP.md`)
- **Before 1A:** nothing. The first APK builds without any secrets. Only add the stable debug keystore secret (I will provide a workflow that generates it for you).
- **Before 1E:** create a free Supabase project, run the provided SQL, add 2 secrets to GitHub; create a Google Cloud project with an OAuth client (Android + Web) and the Drive API enabled, then add 1 secret.
- **Phase 2:** paste your AI API keys inside the app's Settings (never in GitHub).
