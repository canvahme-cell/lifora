# Lifora master plan (v0.27 → v0.31)

> **পরের সেশনে শুরু করার প্রম্পট (কপি করে দিন):**
> "`docs/MASTER_PLAN_v0.27.md` পুরোটা পড়ো, তারপর 'বাস্তবায়নের ক্রম' অনুযায়ী Phase 1 থেকে কাজ শুরু করো।
> প্রতিটা Phase শেষে বিল্ড + টেস্ট চালাও, CHANGELOG আর versionName আপডেট করো, commit করে
> `ccr-ce36ed2d-ron6w5` ব্রাঞ্চে push করো, তারপর পরের Phase-এ যাও। কোনো সিদ্ধান্ত এই ফাইলে আগে থেকে
> লেখা থাকলে আবার জিজ্ঞেস করবে না।"

এই ফাইলে সাতটা কাজের ভাগ আছে: এর্লাম, নামাজে ফোন মোড, Share/Copy শিট, Links, ক্লিপবোর্ড, Secure Vault,
টাইমলাইন, ফাইন্যান্স। প্রতিটায় আছে (১) এখন কোডে কী আছে, (২) পাওয়া বাগ (ফাইল:লাইন), (৩) কী বানাতে হবে,
(৪) গ্রহণযোগ্যতার শর্ত। লাইন নম্বরগুলো v0.26.0 (commit `c1ef9e9`)-এর; কাজের আগে grep করে মিলিয়ে নিতে হবে।

---

## 0. প্রকল্পের নিয়ম (সব Phase-এ মানতে হবে)

- **মডিউল:** `app`, `core/*` (model, data, database, designsystem, ui, security, sync, ai…), `feature/*`।
  বিশুদ্ধ হিসাব (Android ছাড়া) যায় `core/model` বা `core/data`-র `object`-এ, আর তার unit test হয়
  (`QuietWindowTest`, `ClipOfferTest`, `FinanceV2Test`-এর মতো)।
- **ডাটাবেস:** Room, SQLCipher দিয়ে এনক্রিপ্টেড, এখন `version = 9`, AutoMigration ব্যবহার হয়
  (`core/database/.../LiforaDatabase.kt:50-52`), schema export চালু (`core/database/schemas`)।
  নতুন টেবিল বা কলাম মানে version 10, 11… আর `AutoMigration(from = 9, to = 10)`।
  কলামের default মান অবশ্যই দিতে হবে। শুধু ফোনে থাকার টেবিল `SyncSchema.LOCAL_ONLY`-তে যোগ হবে।
- **লেখা (string):** প্রতিটা নতুন string `values/strings.xml` **আর** `values-bn/strings.xml` দুই জায়গাতেই।
  UI-র নিয়ম `docs/UI_GUIDELINES.md`-এ: শুধু আইকনের বাটনেও নাম থাকবে, লেবেল ১-২ শব্দের, InfoTip শুধু জটিল জিনিসে।
- **ভার্সন:** `app/build.gradle.kts`-এর `versionName` (এখন 0.26.0) প্রতিটা Phase-এ বাড়বে। `docs/CHANGELOG.md`-এ
  একই ধাঁচে লিখতে হবে: "What was built" আর "How to test"।
- **বিল্ড/টেস্ট:** `./gradlew :core:model:test :core:data:testDebugUnitTest :app:assembleDebug`।
  SDK আছে `local.properties`-এর `sdk.dir`-এ, আগের সেশনে বিল্ড হয়েছে। কোনো টেস্ট ব্যর্থ হলে সেটা স্কিপ বা বন্ধ
  করা যাবে না।
- **টার্গেট:** compile/target SDK 36, min SDK 26। Android 14+-এর FGS নোটিফিকেশন, Android 10+-এর ক্লিপবোর্ড
  বিধিনিষেধ, Android 13+-এর sensitive clip: এগুলো মাথায় রেখে কাজ করতে হবে।
- **Commit:** প্রতিটা Phase একটা বা কয়েকটা commit। শেষে push `git push -u origin ccr-ce36ed2d-ron6w5`।

---

## 1. এর্লাম: যেকোনো ক্রিয়ায় বন্ধ হয়, অথচ বন্ধ করার উপায় হারিয়ে যায়

### 1.1 এখন যা আছে
- `core/data/.../reminders/AlarmService.kt`: foreground service (mediaPlayback)। একটাই MediaPlayer
  (USAGE_ALARM, looping), ভাইব্রেশন, `ringMinutes` (ডিফল্ট ৩, সর্বোচ্চ ১৫) পরে শব্দ থামে।
  নোটিফিকেশনে Done/Taken/Prayed, Snooze আর Stop বাটন থাকে, full-screen intent দিয়ে কার্ড খোলে।
- `app/.../ReminderPopupActivity.kt`: কার্ড। `singleInstance`, `NO_HISTORY`, বাইরে টাচ করলে `ACTION_STOP_SOUND`।
- `ReminderReceiver` (`ReminderScheduler.kt` ~525-620): DONE/SNOOZE/STOP_SOUND পেলে `AlarmService.stop()`
  চালায় **id না দেখে**।

### 1.2 বাগ
1. আজান, জামাত, বের হওয়া, সেহরি, ইফতারের কার্ডে বন্ধ করার কোনো বাটন নেই (`ReminderPopupActivity` `canDone`)।
   "Lifora খুলুন" চাপলে কার্ড বন্ধ হয়, কিন্তু শব্দ চলতে থাকে।
2. Back জেসচার, Home বা বাইরে টাচ করলে কার্ড চলে যায়। `NO_HISTORY`-এর কারণে কার্ড আর ফেরত আনা যায় না।
3. Android 14+-এ FGS নোটিফিকেশন সোয়াইপ করে সরানো যায়। `setDeleteIntent` নেই, তাই আর ফিরে আসে না।
   ফলে Force Stop ছাড়া উপায় থাকে না।
4. বাইরে টাচ করলেই শব্দ বন্ধ হয়, অর্থাৎ কোনো সিদ্ধান্ত ছাড়াই এর্লাম থেমে যায়।
5. `ringMinutes` পরে চুপ হয়ে যায়, আবার বাজার ব্যবস্থা নেই, এর্লাম হারিয়ে যায়।
6. একসাথে দুটো এর্লাম বাজলে একটার উত্তরে অন্যটাও থামে। কার্ডে `onNewIntent` সামলানো হয়নি।
7. অ্যাপের ভেতরে বাজতে থাকা এর্লাম থামানোর কোনো UI নেই।

### 1.3 যা বানাতে হবে
- **A1. `RingingStore`** (`core/data/reminders`): বাজতে থাকা এর্লামের তালিকা `List<Ringing(id, key, title, text,
  startedAt, cycle)>`, SharedPreferences + `StateFlow`-এ। `AlarmService` এটাই চালাবে। নতুন এর্লাম এলে সারিতে
  যোগ হবে। শব্দ বাজবে সবচেয়ে নতুনটার, বাকিদের নিজস্ব নোটিফিকেশন (id অনুযায়ী) থাকবে।
- **A2. id অনুযায়ী থামানো:** `AlarmService.stop(context, id)`। `ACTION_STOP`-এর সাথে `EXTRA_ID` যাবে।
  তালিকা খালি হলে তবেই `stopForeground` + `stopSelf`। `ReminderReceiver` থেকে `stop(context, id)` ডাকা হবে।
- **A3. নোটিফিকেশন ফিরে আসবে:** `setDeleteIntent` → `ACTION_REPOST` → এর্লাম তখনো তালিকায় থাকলে একই
  নোটিফিকেশন আবার `notify` (FGS-এর id হলে `startForeground` আবার)। `setOngoing(true)`, `setAutoCancel(false)`।
- **A4. কার্ড:**
  - Back চাপলে (`OnBackPressedDispatcher`) শুধু `moveTaskToBack`/finish হবে, শব্দ চলবে।
  - বাইরে টাচ করলে আর শব্দ বন্ধ হবে না, শুধু কার্ড ছোট হবে।
  - `NO_HISTORY` বাদ যাবে। `onNewIntent` দিয়ে নতুন এর্লাম দেখাবে, আর একাধিক থাকলে "আরও ২টা বাজছে" চিপ।
  - **সব কার্ডে একটা বন্ধ করার বাটন থাকবে:** prayer/jamaat/azan/leave/sehri/iftar-এ "বন্ধ করুন" (`ACTION_DONE`
    বা `STOP_SOUND`), prayer/jamaat-এ "পড়েছি"। নোটিফিকেশনেও একই নিয়ম।
  - "Lifora খুলুন" চাপলে অ্যাপ খুলবে আর এর্লাম বাজতে থাকবে, কিন্তু অ্যাপে A5-এর ব্যানার দেখাবে।
- **A5. অ্যাপের ভেতরে:** `MainActivity`/`LiforaApp`-এ `RingingStore.flow` দেখা হবে। কিছু বাজলে উপরে একটা স্থায়ী
  ব্যানার দেখাবে: "⏰ {title} বাজছে — পড়েছি/নিয়েছি · পরে · বন্ধ"। চাপলে কার্ড খুলবে।
- **A6. চক্রে বাজা (উত্তর না দিলে এর্লাম হারায় না):** `ringMinutes` বাজার পর শব্দ থামবে, নোটিফিকেশন থাকবে,
  `repeatGapMinutes` (ডিফল্ট ৫) পরে exact alarm দিয়ে আবার বাজবে। উত্তর না দেওয়া পর্যন্ত চলবে। সেটিংসে "বিরতির পর
  আবার বাজবে: ৩/৫/১০ মিনিট"। আগের "মিস হয়েছে" যুক্তি এর্লামের ক্ষেত্রে আর প্রযোজ্য না।
- **টেস্ট:** `RingingStore` আর চক্রের হিসাব বিশুদ্ধ ফাংশনে (`AlarmCycle.next(...)`)। unit test থাকবে:
  দুটো এর্লাম, একটার উত্তর, সময় শেষ হয়ে আবার বাজা।

### 1.4 গ্রহণযোগ্যতা
- নোটিফিকেশন সোয়াইপ করলে ১ সেকেন্ডের মধ্যে ফিরে আসে। কার্ডে Back চাপলে শব্দ চলে, আর নোটিফিকেশন বা অ্যাপ থেকে
  বন্ধ করা যায়।
- আজানের কার্ডে "বন্ধ করুন" আছে। দুটো এর্লামের একটার উত্তর দিলে অন্যটা বাজতে থাকে।
- কোনো অবস্থাতেই Force Stop লাগে না।

---

## 2. নামাজে ফোন মোড: শুরুতে একবার, শেষে একবার

### 2.1 এখন যা আছে
- `ReminderScheduler.prayerReminders` (`:177-181`): `mode_on` বসে **ওয়াক্ত শুরুতে**, `mode_off` তার
  `modeMinutes` পরে (১০-৪৫, ডিফল্ট ২০)।
- `applyMode` (`:423`) আগের ringer/filter সংরক্ষণ করে মোড বসায়। `restore` (`:438`) আগের অবস্থা ফেরায়,
  তারপর `clear()`।

### 2.2 বাগ
1. `mode_off` মিস হলে (Force Stop, ফোন বন্ধ, OEM ব্যাটারি সেভার, inexact alarm) ফোন সাইলেন্টে আটকে থাকে।
   ফেরানোর কোনো ব্যাকআপ পরীক্ষা নেই।
2. সময়ের মাঝখানে মোড OFF বা নামাজ বন্ধ করলে `mode_off` আর পরিকল্পনায় থাকে না (`:130`, `:177`)।
3. `reschedulePlan` আগে সব অ্যালার্ম বাতিল করে। `plan()` ব্যর্থ হলে `getOrDefault(emptyList())` (`:215`)
   সব মুছে দেয়।
4. `plan().take(80)` (`:124`) মোডের অ্যালার্ম কেটে দিতে পারে।
5. ফেরানো ব্যর্থ হলেও `clear()` চলে (`:447`)।
6. সময় ধরা হয় ওয়াক্ত শুরু থেকে, জামাত থেকে না। জামাতের সময় ফোন বাজতে পারে।
7. ফোন কেন সাইলেন্ট, সেই নোটিফিকেশন বা "এখনই ফেরাও" বাটন নেই।

### 2.3 ইউজারের ঠিক করা নিয়ম (চূড়ান্ত)
1. **শুরুতে একবার:** বাছাই করা মোড বসবে। কিন্তু ফোন আগে থেকে বেশি চুপ থাকলে সেটাই থাকবে।
   ক্রম: `NORMAL < VIBRATE < SILENT < DND`।
2. **শেষে একবার:** ফোন **জেনারেল** (ringer NORMAL + interruption filter ALL) হবে, আগের অবস্থা যা-ই থাকুক।
3. **এর বাইরে সিস্টেম কিছু ছোঁবে না।** নামাজের পরে ইউজারের দেওয়া মোড পরের নামাজের শুরু পর্যন্ত থাকবে।
   প্রতিটা ওয়াক্তে এই চক্র ঘুরবে।
4. **ডিফল্ট সিদ্ধান্ত (ইউজার নিশ্চিত করেননি, এটাই ধরে নাও):** সময়মতো শেষ হলে সবসময় জেনারেল। দেরিতে ধরা
   পড়লে (Force Stop বা ফোন বন্ধের পরে) জেনারেল হবে **শুধু যদি** ফোনের মোড এখনো সিস্টেমের বসানো মোডই থাকে।
   না হলে ইউজার নিজে বদলেছেন, তখন কিছু না করে শুধু `DONE`।

### 2.4 যা বানাতে হবে
- **P1. সময়ের মডেল** (`core/model/prayer/PhoneModeWindows.kt`, বিশুদ্ধ):
  `windows(date, config): List<ModeWindow(id = "ISHA:2026-12-13", start, end)>`।
  সময় ধরা হবে জামাত থেকে: `jamaat - before` থেকে `jamaat + after`। সেটিংসে "আগে ১০ / পরে ২০" (১০-৪৫ থেকে
  বাছাই)। জামাত না থাকলে ওয়াক্ত শুরু থেকে `modeMinutes`। জুমাও ধরা হবে। একটার উপর আরেকটা পড়লে মিলিয়ে একটা।
  `heldUntil` (এর্লাম আটকে রাখা) একই সময়সূচি থেকে আসবে।
- **P2. অবস্থার যন্ত্র** (`PhoneModeState`, বিশুদ্ধ):
  - সংরক্ষিত তথ্য: `{windowId, phase: ACTIVE|DONE|FAILED, applied: PhoneMode, appliedAt}` (শেষ ৩টা সময়ের)।
  - ফাংশন `decide(now, windows, stored, currentMode, settingsOn) -> Action(ApplyMode(m) | SetGeneral |
    MarkDone | None)`।
  - নিয়ম: সময়ের মধ্যে আছি আর সময়টা অজানা → `ApplyMode(max(current, chosen))` + `ACTIVE`।
    সময় শেষ আর `ACTIVE` → সময়মতো হলে `SetGeneral`; দেরিতে হলে (শেষের ২ মিনিটের বেশি পরে) আর
    `current == applied` হলে `SetGeneral`, না হলে `MarkDone`। পুরো সময় পার হয়ে গেছে আর সময়টা অজানা → `MarkDone`।
    সেটিং বন্ধ করলেও `ACTIVE` সময়টা ঠিকমতো শেষ হবে।
- **P3. কারা `decide` চালাবে:** `mode_on`/`mode_off` অ্যালার্ম (exact)। `mode_off`-এর ২ মিনিট পরে একটা অতিরিক্ত
  পরীক্ষা। BOOT_COMPLETED/MY_PACKAGE_REPLACED/TIME_SET। অ্যাপ চালু হলে। প্রতিবার `reschedule`। আর WorkManager-এর
  ১৫ মিনিটের periodic `PhoneModeWorker`, যেটা চলবে শুধু সময় `ACTIVE` থাকলে বা সামনের ২ ঘণ্টায় কোনো সময় থাকলে।
- **P4. Android API:** `PhoneModeController` (`apply(mode)`, `setGeneral()`, `current()`)।
  - SILENT/DND আর DND-এর অনুমতি না থাকলে VIBRATE (এখনকার মতো)।
  - `setGeneral` ব্যর্থ হলে (SecurityException) অবস্থা হবে `FAILED`, পরের পরীক্ষায় আবার চেষ্টা, আর নোটিফিকেশনে
    অনুমতি চাওয়া। `clear()` হবে শুধু সফল হলে।
  - Android 15-এর implicit zen rule-এর জন্য `setInterruptionFilter(ALL)` ডাকা হবে।
- **P5. চলমান নোটিফিকেশন** (low importance, silent): "🕌 ইশার জামাত — ৮:২০ পর্যন্ত সাইলেন্ট", সাথে
  "এখনই জেনারেল করো" বাটন। বাটন চাপলে `SetGeneral` + `DONE`।
- **P6. পরিকল্পনার নিরাপত্তা:**
  - `plan()` ব্যর্থ হলে পুরনো অ্যালার্ম মুছবে না: আগে নতুন পরিকল্পনা বানাও, তারপর পুরনোগুলো বাতিল করো।
  - মোডের অ্যালার্ম ৮০-র সীমার বাইরে।
  - পুরনো `applyMode`/`restore` আর `phone_mode` prefs থেকে migration: পুরনো prefs-এ `ringer` থাকলে প্রথম
    `decide`-এ সেটাকে `ACTIVE` ধরা হবে।
- **টেস্ট** (`PhoneModeStateTest`): সময়মতো শুরু ও শেষ; আগে থেকে সাইলেন্ট থাকলে শেষে জেনারেল; Force Stop-এর পরে
  দেরিতে ধরা পড়া (অপরিবর্তিত হলে জেনারেল, ইউজার বদলালে কিছু না); ফোন বন্ধ অবস্থায় পুরো সময় পার; মাঝখানে
  সেটিং OFF; দুই সময় একটার উপর আরেকটা; জামাত-ভিত্তিক সময়; DST/time-set।

### 2.5 গ্রহণযোগ্যতা
- Force Stop বা রিবুটের পরেও ১৫ মিনিটের মধ্যে ফোন জেনারেলে ফেরে।
- নামাজের পরে ইউজার নিজে সাইলেন্ট করলে পরের নামাজ পর্যন্ত সাইলেন্টই থাকে।

---

## 3. Share/Copy শিট "মাঝে মাঝে কাজ করে না": বাগ

### 3.1 প্রবাহ
- Share, টেক্সট সিলেক্ট করে "Add to Lifora" (PROCESS_TEXT), QS tile "Lifora capture" আর widget, সবই খোলে
  `app/.../QuickCaptureActivity.kt` → `FloatingCapture` → `CaptureFlowViewModel` (`feature/inbox/CaptureFlow.kt`)।
- অ্যাপ সামনে এলে `MainActivity.onWindowFocusChanged` → `SharedIntake.checkClipboard` → `ClipOffer.check` →
  `ClipOfferBanner` ("কপি করা লেখা পাওয়া গেছে")।

### 3.2 পাওয়া বাগ (নিশ্চিত)
1. **S1 (মূল):** `QuickCaptureActivity` হলো `launchMode="singleTask"` (manifest ~64-83), অথচ `onNewIntent`
   override নেই। শিট পেছনে থাকা অবস্থায় (Home চাপা, Done না চেপে) নতুন Share বা "Add to Lifora" এলে নতুন লেখা
   **উপেক্ষিত হয়**। পুরনো শিট (আগের ফল "Saved" সহ) দেখায়। `CaptureFlowViewModel.start()` লেখা বসায় শুধু
   `phase == Editing && text.isEmpty()` হলে, আর `checkedClip`/`openedEmpty` একবারই হিসাব হয়।
2. **S2:** `LinkRepository.save` (`core/ai/LinkRepository.kt:39-46`) ফেরত দেওয়ার আগে `fill(id)` দিয়ে পেজ
   নেটওয়ার্ক থেকে পড়ে। নেট ধীর হলে শিট অনেকক্ষণ "Saving…" দেখায়। ইউজার বাইরে টাচ করলে (`onDone` → finish →
   `viewModelScope` বাতিল) সেভ বা শিরোনাম পড়া মাঝপথে বাতিল হয়।
3. **S3:** `ClipOffer.check` ব্যানার দেখানোর **আগেই** `offered_at` লিখে ফেলে। ব্যানার না দেখালে (লক, অন্য
   শিট খোলা, rotation) সেই কপি আর কখনো দেখানো হয় না।
4. **S4:** কিছু OEM `ClipDescription.timestamp = 0` দেয়, তখন `shouldOffer` কখনো সত্য হয় না।
   বিকল্প হিসেবে লেখার hash মিলিয়ে দেখতে হবে।
5. **S5:** Links-এ "Copy" (`LinksScreen.kt:160`, `LinkDetailScreen` ~348) Android ১২ বা তার নিচে কোনো নিশ্চিতকরণ
   দেখায় না। Share `runCatching`-এ চুপচাপ ব্যর্থ হয়।
6. **S6:** `leftApp` শুধু `MainActivity.onStop`-এ লেখা হয়। QuickCapture থেকে কপি করা লেখাও পরে "অন্য অ্যাপের
   কপি" হিসেবে অফার হতে পারে।

### 3.3 সমাধান
- `QuickCaptureActivity.onNewIntent`: `setIntent(intent)`, তারপর লেখা বের করে `CaptureFlowViewModel.reset(text)`।
  phase হবে Editing, ফল মুছে যাবে, আর `pasted`/`checkedClip` রিসেট হবে। বিকল্প: `launchMode` হবে `standard` আর
  `FLAG_ACTIVITY_CLEAR_TASK` (সহজ ও নিরাপদ)। প্রথমটাই পছন্দ।
- Link সেভ হবে দুই ধাপে: `save` তখনই রেকর্ড লিখে id ফেরত দেবে। `fill` চলবে application scope-এ বা WorkManager
  `LinkFillWorker`-এ (নেট না থাকলে পরে আবার চেষ্টা)। শিট সাথে সাথে "Links-এ সেভ হয়েছে" দেখাবে।
- `ClipOffer`: `offered_at` লেখা হবে ব্যানার দেখানো হলে বা "না" চাপলে। timestamp 0 হলে hash দিয়ে মেলানো হবে।
- সব কপি যাবে একটা `ClipboardHub.copy(label, text, sensitive)` দিয়ে (§5)। Android ১২ বা নিচে Snackbar/Toast
  "কপি হয়েছে"। Share ব্যর্থ হলে বার্তা দেখাবে।
- **টেস্ট:** Robolectric বা instrumented দরকার নেই; `CaptureFlowViewModel.reset` আর `ClipOffer` নিয়মের unit test।

---

## 4. Links সেকশন: ক্যাটাগরি, প্লেয়ার, আরও ডায়নামিক

### 4.1 এখন যা আছে
- লিংক হলো `RecordKind.LINK` রেকর্ড, ডেটা `LinkData` (`core/model/records/Links.kt`): url, site, video,
  image, later/watched, seconds, parts…
- `LinksScreen`: সার্চ, চিপ (সব/ভিডিও/সাইট/পরে দেখব), "ফোল্ডার" = ট্যাগ।
- `LinkDetailScreen`: WebView প্লেয়ার (`playerUrl`, embed), AI সারাংশ, কোর্সের অংশ, "আজ রাতে দেখব" রিমাইন্ডার।
- ঘাটতি: আসল ফোল্ডার বা ক্যাটাগরি নেই, থাম্বনেইল দেখায় না, ভিডিও কোথায় থেমেছিল মনে রাখে না, embed-এর ভেতরের
  ত্রুটি (YouTube "Video unavailable", 150/153) ধরা পড়ে না, URL normalize হয় না (utm, `youtu.be` বনাম
  `youtube.com` হলে একই ভিডিও দুবার সেভ হয়), বাল্ক কাজ নেই।

### 4.2 ক্যাটাগরি সিস্টেম
- **ফোল্ডার:** নতুন `RecordKind.LINK_FOLDER` রেকর্ড (title, icon emoji, color, `parentId` দিয়ে সাব-ফোল্ডার,
  sort)। রেকর্ড হওয়ায় সিঙ্ক আর ট্রাশ বিনা খরচে পাওয়া যায়। লিংকের `Record.parentId` = ফোল্ডারের id (লিংকে এখন
  `parentId` ব্যবহার হয় না; কাজের আগে grep করে নিশ্চিত হতে হবে)। ট্যাগ থাকবে লেবেল হিসেবে।
- **স্মার্ট ক্যাটাগরি** (স্বয়ংক্রিয়, শুধু ফিল্টার, কোনো ডেটা লেখে না): ভিডিও, YouTube, Facebook, প্রবন্ধ, PDF,
  শপিং, GitHub/কোড, ডকুমেন্ট (Google Drive/Docs), সংবাদ। `LinkTools.kind(url)` বিশুদ্ধ ফাংশনে, টেস্টসহ।
- **নিয়ম:** "এই সাইটের লিংক সবসময় এই ফোল্ডারে" (`LinkRules`, `InboxRules`-এর মতো)। সেভ করার সময় আপনাআপনি
  প্রযোজ্য হবে। AI থাকলে ফোল্ডারের প্রস্তাবও দেবে।
- **UI:** উপরে ফোল্ডারের চিপ বা গ্রিড, সাথে ফোল্ডার তৈরি, নাম বদল, রং ও আইকন বাছাই, সরানো। লম্বা চাপে একাধিক
  বাছাই করে ফোল্ডারে সরানো, ট্যাগ দেওয়া, মোছা, শেয়ার। সাজানোর ক্রম: নতুন, পুরনো, শিরোনাম, সাইট, না-দেখা আগে।

### 4.3 তালিকা ও কার্ড
- `og:image` থাম্বনেইল (Coil, ডিস্কে cache)। ভিডিওতে সময়কাল আর কতটা দেখা হয়েছে তার বার।
- সোয়াইপ: ডানে → পরে দেখব, বামে → মুছুন (Undo সহ)। ট্যাপে ডিটেইল, আর ছোট আইকন দিয়ে সরাসরি চালানো।
- কপি বা শেয়ার করলে নিশ্চিতকরণ (§3)। শেয়ারে title + url + (থাকলে) সারাংশ।
- **ডুপ্লিকেট:** `LinkTools.normalize(url)` (utm_*/fbclid/si বাদ; `youtu.be/ID` আর `youtube.com/watch?v=ID` এক;
  host ছোট হাতের)। `LinkData.key` হিসেবে সংরক্ষণ। একই লিংক আবার এলে পুরনোটা উপরে আসবে আর "আবার সেভ হয়েছে"
  দেখাবে। মাইগ্রেশনে পুরনো লিংকের key বসাতে হবে।

### 4.4 প্লেয়ার
- **YouTube:** `embed?enablejsapi=1` দিয়ে IFrame Player API, সাথে JS bridge (`addJavascriptInterface`, শুধু
  নিজের embed পেজের জন্য):
  - `onError` (2/5/100/101/150/153) পেলে "এখানে চলছে না — YouTube-এ খুলুন" বাটন, আর `failed` সত্য।
  - প্রতি ৫ সেকেন্ডে আর বিরতিতে `getCurrentTime` থেকে `LinkData.positionSec` সংরক্ষণ। পরের বার সেখান থেকেই শুরু।
  - শেষ ৯০% দেখা হলে `watched = true`, আর কোর্সের অংশ স্বয়ংক্রিয়ভাবে +১।
  - গতি (০.৫x-২x), ১০ সেকেন্ড আগে/পরে, playlist-এ পরের ভিডিও।
- **অন্যান্য সাইট (Facebook, Vimeo…):** এখনকার embed-ই থাকবে। পেজ লোড হলে timeout (১৫ সেকেন্ড) পার হলে "সাইটের
  অ্যাপে খুলুন"।
- **সরাসরি ফাইল** (`.mp4/.m3u8/.mp3`, Drive-এর সরাসরি লিংক): Media3 ExoPlayer, background audio আর notification
  controls (MediaSession)। নতুন dependency `androidx.media3`।
- **Picture-in-Picture:** LinkDetail থেকে অ্যাপ ছাড়লে PiP (`enterPictureInPictureMode`, 16:9)। Activity-তে
  `supportsPictureInPicture` লাগবে (MainActivity-তে যোগ, শুধু প্লেয়ার চললে PiP)।
- **মিনি প্লেয়ার:** অন্য স্ক্রিনে গেলে নিচে ছোট বার। WebView প্লেয়ার একটা holder-এ থাকবে (`PlayerHost`,
  application-scope, একটাই WebView)।
- **নিরাপত্তা:** JS bridge শুধু `youtube.com/embed`-এর মূল ফ্রেমে। `shouldOverrideUrlLoading` এখনকার মতো
  বাইরের লিংক বাইরে খুলবে।
- **YouTube-এর শর্ত:** স্ক্রিন বন্ধ থাকা অবস্থায় YouTube-এর অডিও চালানো যাবে না (YouTube-এর শর্ত বিরোধী)।
  PiP চলবে।

### 4.5 আরও ফিচার
- "দেখার তালিকা" বা queue: পরে দেখব-এর ক্রম সাজানো, "পরেরটা চালাও"।
- পড়ার জন্য প্রবন্ধ: `pageText` দিয়ে "Reader mode" (অফলাইনে পড়া যায়, লেখা রেকর্ডে cache)।
- Import/Export: একাধিক লিংক একসাথে পেস্ট করলে সব আলাদা হয়ে সেভ হবে। Chrome bookmarks HTML import।
- লিংকের নোট (body), রেটিং ⭐, পিন।

### 4.6 ডেটা পরিবর্তন
`LinkData`-তে যোগ হবে: `key: String = ""`, `positionSec: Long = 0`, `lastPlayedAt: Long = 0`,
`pinned: Boolean = false`, `rating: Int = 0`, `kind: String = ""`, `readerText: String = ""` (সীমা ২০KB)।
সবগুলোর default আছে, তাই JSON-এর জন্য migration লাগবে না।

---

## 5. ক্লিপবোর্ড ইতিহাস (নতুন)

### 5.1 Android-এর সীমা (গবেষণার সারাংশ, পরিকল্পনা এর উপর দাঁড়িয়ে)
- Android 10+-এ **ক্লিপবোর্ড পড়তে পারে শুধু focus-এ থাকা অ্যাপ বা ডিফল্ট কীবোর্ড (IME)**। পেছনে থেকে "যা কপি
  হয় সব" স্বয়ংক্রিয়ভাবে ধরা সাধারণ অ্যাপের পক্ষে **সম্ভব না**।
  `addPrimaryClipChangedListener` পেছনে কাজ করে না।
- Android 12+-এ পড়লে "Lifora pasted from your clipboard" toast দেখায়। Android 13+-এ sensitive clip
  (`EXTRA_IS_SENSITIVE`) থাকে, আর সিস্টেম কিছুক্ষণ পরে ক্লিপবোর্ড মুছে দেয়।
- **লেখা** (`setPrimaryClip`) পেছন থেকেও করা যায়।
- Accessibility service দিয়ে পড়া: Play policy-র ঝুঁকি আছে, **করা হবে না**। নিজস্ব কীবোর্ড (IME): বড় কাজ,
  ভবিষ্যতের জন্য।
- তাই কৌশল হলো: **"যখনই Lifora focus পায়, নতুন কপি নিজে থেকে সেভ হবে"**। আর focus দেওয়ার এক-ট্যাপের পথ সবখানে
  থাকবে: নোটিফিকেশন বাটন, QS tile, ভাসমান বাবল, টেক্সট সিলেক্ট মেনু, Share।

### 5.2 ডেটা
- নতুন Room টেবিল `clip_item` (DB v10, **LOCAL_ONLY**, সিঙ্ক হবে না; সেটিংসে "সিঙ্ক করুন" পরে):
  `id, text, kind (TEXT|LINK|PHONE|EMAIL|OTP|AMOUNT|CODE|ADDRESS), hash (normalize করা লেখার SHA-256), source
  ("in_app"|"focus"|"tile"|"notif"|"share"|"select"), pinned, sortOrder, createdAt, lastUsedAt, useCount,
  expiresAt (null = নিয়ম অনুযায়ী)`। index: `pinned, createdAt`, `hash` unique।
- ডুপ্লিকেট: একই hash এলে নতুন সারি হবে না, `lastUsedAt` আর `useCount` বাড়বে, উপরে উঠবে।
- `ClipKind.detect(text)` (বিশুদ্ধ, টেস্টসহ): URL, ফোন (BD +880/01…), ইমেইল, OTP (৪-৮ সংখ্যা, "code/OTP/কোড"
  শব্দের কাছে), টাকা (৳/Tk/BDT), কোড (একাধিক লাইন আর `{};` চিহ্ন), ঠিকানা।
- **গোপনীয়তা:**
  - sensitive clip (এবং Vault-এর কপি, যা এখনই sensitive হিসেবে কপি হয়, `SecretsRepository.kt:537-557`)
    **কখনো সেভ হবে না**।
  - OTP হলে `expiresAt = +10 মিনিট`।
  - পাসওয়ার্ডের মতো দেখতে লেখা (লম্বা, শব্দ নেই, mixed): সেটিং "সন্দেহজনক পাসওয়ার্ড সেভ করবে না", ডিফল্ট চালু।
  - টেক্সটের সর্বোচ্চ দৈর্ঘ্য ১০,০০০ অক্ষর।

### 5.3 ধরার পথ
1. **অ্যাপের ভেতরের কপি:** সব কপি যাবে `ClipboardHub.copy(...)` দিয়ে, যেটা ইতিহাসেও সেভ করবে
   (`source = in_app`)। কোডে সব `setPrimaryClip` এটা দিয়ে বদলাতে হবে: finance, links, assistant, settings…
   (`grep setPrimaryClip`)।
2. **focus পেলে:** `MainActivity.onWindowFocusChanged(true)`-এ `ClipboardHub.captureIfNew()` চলবে (timestamp/hash
   দিয়ে নতুন কিনা দেখে)। সেটিং "ক্যাপচার মোড": **নিজে সেভ** (ডিফল্ট) / জিজ্ঞেস করবে (এখনকার ব্যানার) / বন্ধ।
   `ClipOffer`-এর ব্যানার থাকবে "জিজ্ঞেস করবে" মোডে, আর সেখানে "Inbox-এ যোগ করুন" বাটনও থাকবে।
3. **ক্লিপবোর্ড নোটিফিকেশন** (ঐচ্ছিক, low importance, ongoing, `VoiceBubbleService`-এর মতো), "📋 Lifora
   ক্লিপবোর্ড":
   - বাটন: **"কপি করা সেভ"** → `ClipGrabActivity` (স্বচ্ছ, `Theme.Lifora.Floating`,
     `excludeFromRecents`, `noHistory`) → `onWindowFocusChanged`-এ পড়ে সেভ করে → ছোট toast → `finish()`।
   - বাটন: **"ইতিহাস"** → ভাসমান ক্লিপবোর্ড শিট (`ClipboardSheetActivity`, QuickCapture-এর মতো ভাসমান)।
   - বাটন: **"শেষটা কপি"** বা পিন করা প্রথমটা আবার ক্লিপবোর্ডে (পেছন থেকে লেখা যায়)।
   - Expanded দৃশ্যে শেষ ৩টা ক্লিপ।
4. **QS tile** "📋 কপি সেভ" (`ClipTileService`): `ClipGrabActivity` খুলবে (`startActivityAndCollapse`
   PendingIntent, এখনকার `CaptureTileService`-এর মতো)।
5. **টেক্সট সিলেক্ট মেনু:** নতুন `activity-alias` "Lifora ক্লিপবোর্ডে রাখুন" (PROCESS_TEXT)। ক্লিপবোর্ডের
   অনুমতি ছাড়াই সরাসরি সেভ হয়, তারপর `finish`।
6. **Share target:** "Lifora ক্লিপবোর্ড" (SEND text/plain alias)।
7. **ভাসমান বাবল** (`VoiceBubble`): লম্বা চাপে "কপি সেভ" (`ClipGrabActivity` খোলে)।
8. **QuickCapture শিটে "📋 ক্লিপবোর্ড" চিপ:** সাম্প্রতিক ক্লিপ এক ট্যাপে শিটে বসানো যাবে।

### 5.4 UI: ক্লিপবোর্ড স্ক্রিন (More → ক্লিপবোর্ড, আর ভাসমান শিট)
- উপরে সার্চ, তার নিচে ধরন অনুযায়ী চিপ (সব · লিংক · ফোন · OTP · টাকা · কোড · টেক্সট), তারপর **📌 পিন করা**
  অংশ (ড্র্যাগ করে সাজানো যায়), তারপর তারিখ অনুযায়ী (আজ / গতকাল / এই সপ্তাহ / আগে)।
- **ট্যাপ = কপি** (সাথে "কপি হয়েছে"), সেই ক্লিপ উপরে ওঠে।
- **সোয়াইপ বামে = মুছুন** (Undo Snackbar), **সোয়াইপ ডানে = পিন/আনপিন**। Material3 `SwipeToDismissBox`।
- লম্বা চাপে একাধিক বাছাই: মুছুন, পিন, একসাথে কপি (লাইন দিয়ে জোড়া), শেয়ার।
- ধরন অনুযায়ী দ্রুত বাটন:
  - লিংক → Links-এ সেভ বা খুলুন
  - ফোন → কল, WhatsApp, যোগাযোগে রাখুন
  - টাকা → খরচ বা আয় হিসেবে যোগ (TxnEditor-এ টাকা বসানো অবস্থায়)
  - টেক্সট → Inbox, নোট, টাস্ক
  - OTP → কপি (মেয়াদ দেখাবে)
- এডিট (লেখা ঠিক করা), পিন করা ক্লিপের শিরোনাম বা লেবেল (যেমন "বাসার ঠিকানা")।
- **Home widget** (পরে): পিন করা ক্লিপ, এক ট্যাপে কপি।

### 5.5 সেটিংস (Settings → ক্লিপবোর্ড)
- ক্লিপবোর্ড ইতিহাস: চালু/বন্ধ।
- ক্যাপচার মোড: নিজে সেভ / জিজ্ঞেস / বন্ধ।
- **স্বয়ংক্রিয়ভাবে মুছবে:** ১ দিন / ৭ দিন / **৩০ দিন (ডিফল্ট)** / ৯০ দিন / কখনো না। **পিন করা কখনো মুছবে না।**
- সর্বোচ্চ সংখ্যা: ২০০ / ৫০০ (ডিফল্ট) / ১০০০। পুরনো, পিন-না-করা আগে যাবে।
- OTP-র মেয়াদ: ৫ / ১০ / ৩০ মিনিট।
- সন্দেহজনক পাসওয়ার্ড সেভ করবে না: চালু।
- নোটিফিকেশন বার দেখাবে: চালু/বন্ধ। QS tile যোগ করার নির্দেশনা।
- "পিন-না-করা সব মুছুন" বাটন (নিশ্চিতকরণসহ)।
- মোছার কাজ: `ClipPurgeWorker` (WorkManager, দিনে একবার) আর অ্যাপ চালু হলে।

### 5.6 গ্রহণযোগ্যতা
- অন্য অ্যাপে কপি করে নোটিফিকেশনের "কপি সেভ" চাপলে ১ সেকেন্ডে সেভ হয়।
- Lifora খুললে নতুন কপি নিজে থেকে ইতিহাসে আসে।
- Vault-এর কপি কখনো আসে না। পিন করা ক্লিপ ৩০ দিন পরেও থাকে।
- সোয়াইপে মোছা হয় আর Undo-তে ফেরে।

---

## 6. Secure Vault: App/Project-এর ভেতরেই Signing key, তাৎক্ষণিক ফিল্টার, আরও ফিচার

### 6.1 এখন যা আছে
- `core/model/secrets/Secrets.kt`: `SecretItem(fields, tags, links, favorite, template…)`। ফিল্ডের ধরন
  `FieldType`: PASSWORD, PIN, SECRET, OTP… টেমপ্লেট আছে `SIGNING_KEY` (alias, keystore/key password,
  `keystore_base64`, sha1, sha256) আর `APP_PROJECT` (platform, package, repo…)।
- App আর Signing key আলাদা আইটেম, `links` দিয়ে যুক্ত (`ItemDetailScreen:78-119`)।
- তালিকার ফিল্টার শুধু: সার্চ, প্রিয়, `SecretGroup` (`VaultGateScreen.kt:279-293`)।
- কপিতে sensitive ফ্ল্যাগ থাকে আর ৩০ সেকেন্ডে মুছে যায় (`SecretsRepository.kt:537`)।

### 6.2 আইটেমের ভেতরে অংশ (Sections)
- `SecretItem`-এ যোগ হবে `sections: List<SecretSection> = emptyList()`, যেখানে
  `SecretSection(id, title, template: String, fields: List<SecretField>, collapsed: Boolean = false)`।
  JSON-এ `ignoreUnknownKeys` চালু, default আছে, তাই পুরনো ডেটা ঠিক থাকবে।
- App/Project-এর এডিটরে **"+ অংশ যোগ করুন"**। বাছাই করা যাবে Signing key (Upload key / App signing key),
  Firebase, Play Console, App Store, Database, API keys, Hosting/Server, Domain, Custom। প্রতিটা অংশ ভাঁজ করা
  যায় এমন কার্ড, নিজস্ব ফিল্ডসহ। ফিল্ড সরানো, অংশের ক্রম বদলানো যাবে।
- নির্দেশনা (UI-তে InfoTip): **এই প্রজেক্টের নিজস্ব জিনিস অংশে রাখুন। কয়েকটা প্রজেক্টে একই জিনিস (যেমন একটা
  GitHub অ্যাকাউন্ট) হলে link করুন।**
- "অংশকে আলাদা আইটেম করুন" আর "আলাদা আইটেমকে এই প্রজেক্টের অংশ করুন" (link করা SIGNING_KEY আইটেম টেনে আনা):
  migration-এর সাহায্য হিসেবে, ঐচ্ছিক।
- `searchText()` আর `subtitle()`-এ sections-এর ফিল্ডও ধরা হবে (গোপন মান বাদ)।

### 6.3 Signing key ভালোভাবে
- **FieldType.FILE** (নতুন): keystore ফাইল (`.jks/.keystore/.p12`) SAF দিয়ে বাছাই। বাইট এনক্রিপ্ট হবে vault-এর
  key দিয়ে (AES-GCM, `core/security`-র এখনকার পথে)। রাখা হবে app files-এর `vault_files/<uuid>.bin`-এ।
  ফিল্ডে থাকবে `{fileId, name, size, sha256}`। ফাইল export হবে SAF "Save as" দিয়ে, আর প্রতিটা export log হবে।
- **স্বয়ংক্রিয় পড়া:** keystore password দিলে `KeyStore.getInstance("PKCS12")` দিয়ে খুলে দেখাবে: alias-এর
  তালিকা, সার্টিফিকেটের SHA-1/SHA-256/MD5, মেয়াদ (notAfter), owner। এগুলো ফিল্ডে বসবে।
  **JKS Android-এ চলে না:** বার্তা দেখাবে, আর `keytool -importkeystore … -deststoretype pkcs12` কমান্ড কপি
  করার বাটন থাকবে।
- **কপি করার বাটন:**
  - `keystore.properties` (storeFile/storePassword/keyAlias/keyPassword) স্নিপেট
  - Gradle `signingConfigs` স্নিপেট
  - GitHub Actions secrets (base64 আর নাম)
  - SHA-1/256 (Firebase/Google Sign-in-এর জন্য)
- **মেয়াদ বা নবায়নের রিমাইন্ডার:** DATE ফিল্ড বা সার্টিফিকেটের notAfter থেকে ৩০ দিন আগে নোটিফিকেশন।

### 6.4 তাৎক্ষণিক ফিল্টার
- **দুই রকম দৃশ্য:** "আইটেম" (এখনকার মতো) আর **"ফিল্ড"** (নতুন)।
- ফিল্ড দৃশ্যে প্রতিটা গোপন ফিল্ড আলাদা সারিতে দেখাবে: আইটেম ও অংশের নাম · ফিল্ডের নাম · মুখোশ পরানো মান,
  সাথে 👁 দেখুন আর 📋 কপি।
- **ফিল্টারের চিপ** (দুই দৃশ্যেই):
  - পাসওয়ার্ড · PIN · API key/Token (SECRET) · OTP (চলমান কোডসহ) · Signing key · কার্ড · Wi-Fi · URL · নোট
  - ★ প্রিয় · ট্যাগ · টেমপ্লেট/গ্রুপ
  - **নিরাপত্তা:** দুর্বল · একই পাসওয়ার্ড কয়েক জায়গায় · ১ বছরের বেশি পুরনো
  - **শীঘ্রই মেয়াদ শেষ** (DATE: expires/renewal/notAfter ৬০ দিনের মধ্যে)
  - সম্প্রতি ব্যবহৃত (`secret_log` থেকে)
- একাধিক চিপ একসাথে (AND)। সাজানো: নাম / সম্প্রতি বদলানো / সম্প্রতি ব্যবহৃত।
  "ফিল্টার সংরক্ষণ" (নাম দিয়ে) পরে।
- বিশুদ্ধ `VaultFilter.apply(items, query, chips): List<Row>` (টেস্টসহ)। দুর্বলতা মাপার হিসাব
  (`PasswordHealth`: দৈর্ঘ্য, ধরন, পুনরাবৃত্তি) আলাদা ফাংশনে। **কখনো গোপন মান log বা সার্চ index-এ যাবে না।**

### 6.5 আরও ফিচার
- **OTP বোর্ড:** সব TOTP কোড এক স্ক্রিনে, কাউন্টডাউনসহ।
- **পাসওয়ার্ড জেনারেটর:** দৈর্ঘ্য, ধরন, শব্দ দিয়ে বানানো পাসফ্রেজ। এডিটরে PASSWORD ফিল্ডের পাশে 🎲।
- **নিরাপত্তা রিপোর্ট কার্ড** (vault-এর হোমে): দুর্বল বা একই পাসওয়ার্ড কতগুলো আর শীঘ্রই মেয়াদ শেষ কতগুলো,
  চাপলে সেই ফিল্টার খুলবে।
- **প্রজেক্ট ড্যাশবোর্ড:** App/Project-এর ডিটেইলে অংশগুলোর সারাংশ, সাথে environment ট্যাগ (dev/staging/prod)।
- আইটেম duplicate, অংশ duplicate। তালিকায় সোয়াইপে দ্রুত কপি (মূল পাসওয়ার্ড বা key)।
- ফিল্ডের ইতিহাস: প্রতিটা সেভে পুরনো মান এনক্রিপ্টেড অবস্থায় শেষ ৫টা (ঐচ্ছিক, পরে)।
- **টেস্ট:** `SecretItemTest` বাড়ানো (sections encode/decode, পুরনো JSON), `VaultFilterTest`,
  `PasswordHealthTest`, keystore parsing (PKCS12 test fixture `src/test/resources`)।

---

## 7. টাইমলাইন: স্ক্রিনশটের মতো আধুনিক দিন ও সপ্তাহের দৃশ্য

### 7.1 স্ক্রিনশট থেকে নেওয়ার মতো জিনিস
- উপরে **সপ্তাহের স্ট্রিপ:** ৭টা গোল কোণের "পিল", তাতে দিনের অক্ষর ও তারিখ। বাছাই করা দিন গাঢ় রঙে ভরা, যেদিন
  কিছু আছে সেদিন নিচে একটা বিন্দু। ডানদিকে মাস ও বছর।
- **উল্লম্ব রেল:** বামে স্ট্যাটাসের নোড (পরের = নীল ঘড়ি, আসছে = ধূসর আইকন, হয়েছে = সবুজ টিক, মিস = লাল), মাঝে
  সংযোগের রেখা।
- **কার্ড:** সময় (বড়), নাম (মোটা), পরিমাণ বা বিবরণ (ছোট), ডানে স্ট্যাটাসের চিপ (Next Dose / Upcoming /
  Taken)। "পরের" কার্ডের নীল বর্ডার আর হালকা ছায়া।
- নিচে নেভিগেশন: Home / Schedule / Meds / Log Book (আমাদের ক্ষেত্রে Health-এর ভেতরে ট্যাব)।
- ওষুধের তালিকার কার্ড: নাম + স্ট্যাটাসের চিপ, পরিমাণ, "⏰ ০৮:১৫ PM | দিনে একবার", "📅 চলমান" বা শেষ তারিখ,
  ডানে ✏️ আর 🗑।

### 7.2 শেয়ার করা কম্পোনেন্ট (`core/designsystem/component/Timeline.kt`)
- `WeekStrip(selected: LocalDate, marks: Map<LocalDate, Int>, onSelect, onWeekChange)`: পাশে সোয়াইপ করলে সপ্তাহ
  বদলায়, মাসে চাপলে DatePicker খোলে, "আজ" বোতাম থাকে। বাংলা/ইংরেজি দিনের নাম `LocalAppFormatter` থেকে।
  শুক্রবার হাইলাইট (ঐচ্ছিক)।
- `TimelineRail(items: List<TimelineEntry>)`, যেখানে
  `TimelineEntry(time, title, subtitle, status: NEXT|UPCOMING|DONE|MISSED|SKIPPED|INFO, icon, accent, onClick,
  actions)`।
  - "এখন" দাগ: বর্তমান সময়ের রেখা।
  - স্ক্রিন খুললে "পরের"-এ স্ক্রল হবে।
  - কার্ডে সোয়াইপ করলে দ্রুত কাজ (যেমন Taken/Skip)।
  - `reduceMotion` মানবে।
  - Accessibility: স্ট্যাটাস লেখায় পড়া যাবে, শুধু রঙে না।
- `StatusChip(status)`: রং `LiforaThemeExtras`-এর রঙের প্যালেট থেকে, ডার্ক থিমেও পড়া যাবে।

### 7.3 কোথায় প্রয়োগ হবে
1. **Health → ওষুধের সময়সূচি** (নতুন "Schedule" ট্যাব):
   - WeekStrip, আর বাছাই করা দিনের সব ডোজের টাইমলাইন (পরিবারের সবার; চিপে কার জন্য)। `TodayDosesCard`-এর
     ডেটা (`MedCourse.planned` + logs) পুনর্ব্যবহার হবে।
   - Taken/Skip সোয়াইপে বা বাটনে। অতীতের দিনে মিস হলে লাল।
   - "Log Book" = `DoseCalendar` বা ইতিহাসের তালিকা, একই রেল দিয়ে।
   - ওষুধের তালিকার কার্ড স্ক্রিনশটের মতো নতুন করে (স্ট্যাটাসের চিপ, সময় | কতবার, চলমান বা শেষ তারিখ, ✏️ 🗑)।
2. **Agenda** (`feature/home/AgendaScreen.kt`): "দিন" দৃশ্য যোগ হবে, তাতে WeekStrip + রেল। এখনকার
   Coming/Done/Missed ট্যাব তালিকা-দৃশ্য হিসেবে থাকবে।
3. **Habits:** দিনের অভ্যাস রেলে (সময় থাকলে সময় অনুযায়ী, না থাকলে "যেকোনো সময়" অংশে)।
4. **নামাজের দিন:** ওয়াক্ত শুরু, আজান, জামাত, বের হওয়া, সাথে "সাইলেন্ট মোড" অংশটা রেলে।
5. **Life Timeline** (`feature/life/TimelineScreen.kt`): মাসের heat-এর নিচে দিনের এন্ট্রিগুলো একই রেলে।
6. **Finance → লেনদেন:** তারিখ অনুযায়ী গ্রুপ, আর ঐচ্ছিক রেলের দৃশ্য (আয় সবুজ, খরচ লাল নোড)।

### 7.4 গ্রহণযোগ্যতা
- ৬টা জায়গায় একই কম্পোনেন্ট ব্যবহার হয়। বাংলা ও ইংরেজি, ডার্ক ও লাইট, বড় ফন্ট, সবকটায় ঠিক দেখায়।
- `TimelineMathTest` বাড়ানো হবে স্ট্যাটাস হিসাবের জন্য (NEXT হবে প্রথম না-হওয়া ভবিষ্যৎ এন্ট্রি)।

---

## 8. ফাইন্যান্স: এক ক্লিকে হিসাব মেলানো, স্বাস্থ্য পরীক্ষা, মোছার পদ্ধতি

### 8.1 এখন যা আছে
- ব্যালেন্স সবসময় হিসাব করে বের করা হয়: `FinanceMath.balance = openingBalance + সব লেনদেনের প্রভাব`।
- এক অ্যাকাউন্টের "আসল ব্যালেন্স" দিলে `TransactionRepository.adjustBalance` (`:66`) ADJUST_IN/OUT তৈরি করে
  (`DetailScreens.kt:137`)।
- মোছা: `TransactionRepository.moveToTrash` (`:98`)। বাকিতে বিক্রি হলে সাথের due-ও যায়। ledger-এর সারি এডিটর থেকে
  due-তে পাঠানো হয় (`TxnEditorScreen.kt:81`)। `LedgerRepository.deletePayment`/`moveToTrash` চলে
  `db.withTransaction`-এ।
- অ্যাকাউন্ট শুধু archive করা যায়, মোছা যায় না।

### 8.2 বাগ বা দুর্বলতা
1. `TransactionRepository.moveToTrash`/`restore` **`db.withTransaction`-এ নেই**। মাঝপথে ব্যর্থ হলে due আর
   লেনদেন অসঙ্গত থাকে।
2. সব অ্যাকাউন্ট একসাথে মেলানোর উপায় নেই। ভুলের উৎস (অনাথ সারি, ডুপ্লিকেট) খোঁজার কোনো টুল নেই।
3. মোছার সময় ব্যালেন্স রাখার বিকল্প নেই। সাথে কী কী যাবে, তা আগে দেখায় না।
4. অ্যাকাউন্ট মোছা বা লেনদেন অন্য অ্যাকাউন্টে সরানোর উপায় নেই।

### 8.3 "হিসাব মেলান" স্ক্রিন (Finance → Accounts → ⚖️)
- সব অ্যাকাউন্টের তালিকা: অ্যাপের ব্যালেন্স | **আসল ব্যালেন্স** (ইনপুট, ডিফল্ট = অ্যাপের) | পার্থক্য (রঙে)।
  উপরে "সব মিলেছে ✓" বা "৩টা অ্যাকাউন্টে মোট ৳১,২৫০ পার্থক্য"।
- প্রতিটা পার্থক্যের জন্য পদ্ধতি বাছাই:
  - **(ক) সমন্বয় এন্ট্রি (ডিফল্ট):** ADJUST_IN/OUT। ইতিহাসে থাকে, লাভ-ক্ষতিতে গোনা হয় না।
  - **(খ) শুরুর ব্যালেন্স বদলান:** ইতিহাসে কিছু যোগ হয় না, শুধু `openingBalanceMinor` বদলায়। শুরুর ভুলের
    জন্য। সতর্কবার্তা: অতীতের রিপোর্টে ব্যালেন্স বদলাবে।
  - **(গ) ভুলে যাওয়া লেনদেন হিসেবে:** খরচ বা আয় (ক্যাটাগরি বাছাই) হিসেবে যোগ হবে, লাভ-ক্ষতিতে গোনা হবে।
- **"এক ক্লিকে সব মেলান"** বোতাম: সব পরিবর্তন **একটা** `db.withTransaction`-এ হবে, তারপর ফলের সারাংশ আর
  **একটা Undo** (তৈরি হওয়া id-গুলো মনে রেখে)।
- বিশুদ্ধ `Reconcile.plan(accounts, balances, inputs, mode) -> List<Change>` (টেস্টসহ)।
  রিপোজিটরিতে `reconcile(changes)`।

### 8.4 "হিসাব স্বাস্থ্য পরীক্ষা" (Finance → ⋮ → হিসাব চেক)
বিশুদ্ধ `FinanceAudit.run(accounts, txns, dues, payments): List<Issue>`। প্রতিটা Issue-এর ধরন, ব্যাখ্যা আর ঠিক
করার উপায় থাকবে:
- লেনদেনের অ্যাকাউন্ট নেই বা মুছে গেছে → অন্য অ্যাকাউন্টে সরান / মুছুন
- `dueId`/`refDueId`-এর due ট্রাশে, অথচ লেনদেন সক্রিয় (বা উল্টো) → একসাথে ট্রাশ / একসাথে ফেরান
- DuePayment-এর `txnId` মুছে গেছে, বা লেনদেনের payment নেই → payment আবার তৈরি / মুছুন
- due-তে বেশি পরিশোধ (`overpaid`) → পার্থক্য ফেরতের এন্ট্রি / payment ঠিক করুন
- **সম্ভাব্য ডুপ্লিকেট:** একই ধরন, অ্যাকাউন্ট আর পরিমাণ, ২ মিনিটের মধ্যে → একটা রাখুন
- লেনদেনের মুদ্রা ≠ অ্যাকাউন্টের মুদ্রা, rate নেই → rate দিন / ঠিক করুন
- ক্যাশ বা bKash-এর মতো অ্যাকাউন্টে ব্যালেন্স ঋণাত্মক → মেলান (§8.3)
- একই অ্যাকাউন্টে transfer (from == to, BUSINESS_TRANSFER ছাড়া) → মুছুন

উপরে "নিরাপদগুলো সব ঠিক করুন" (শুধু যেগুলোতে তথ্য হারায় না), বাকিগুলো একটা একটা করে। শেষে Undo।

### 8.5 মোছার পদ্ধতি (FinOS-এর মতো)
লেনদেন মোছার ডায়লগ (এডিটর থেকে, বা ইতিহাসে বাছাই করে একাধিক) এমন হবে:
- **"সাথে যা যাবে"** তালিকা আগে দেখাবে: বাকিতে বিক্রির due ও তার payment, due payment-এর লেনদেন ইত্যাদি
  (বিশুদ্ধ `DeletePlan.of(txn, related)`)।
- বিকল্প ১: **মুছুন, ব্যালেন্সও ফিরবে** (ডিফল্ট; এখনকার আচরণ, ট্রাশে যায়, ৩০ দিন ফেরানো যায়)।
- বিকল্প ২: **শুধু ইতিহাস থেকে সরান, ব্যালেন্স যেমন আছে থাকবে।** লেনদেন ট্রাশে যাবে, আর তার সমান উল্টো প্রভাবের
  ADJUST এন্ট্রি তৈরি হবে (বর্ণনা: "মোছা এন্ট্রির ব্যালেন্স রাখা হলো"), অথবা সেটিং অনুযায়ী opening balance-এ
  যোগ হবে। Transfer হলে দুই অ্যাকাউন্টেই আলাদা ADJUST।
- **পুরনো ইতিহাস পরিষ্কার ("সময় বন্ধ করুন"):** একটা তারিখের আগের সব লেনদেন সরানো হবে। প্রতিটা অ্যাকাউন্টের নিট
  প্রভাব opening balance-এ যোগ হবে, ফলে আজকের ব্যালেন্স অপরিবর্তিত থাকবে।
  - ledger বা due-এর সারি, যাদের due এখনো খোলা, সেগুলো বাদ থাকবে (তালিকায় দেখাবে)।
  - আগে CSV বা Statement export-এর প্রস্তাব (`FinanceExport.kt`)।
  - সতর্কবার্তা: সেই সময়ের রিপোর্ট খালি হবে।
- **অ্যাকাউন্ট মোছা** (ManageScreens):
  - (ক) Archive (এখনকার মতো)
  - (খ) লেনদেনসহ ট্রাশে (ফেরানো যায়)। অন্য অ্যাকাউন্টের সাথে transfer থাকলে সেই অ্যাকাউন্টের ব্যালেন্স ঠিক রাখতে
    সেখানে ADJUST।
  - (গ) সব লেনদেন অন্য অ্যাকাউন্টে সরিয়ে তারপর মোছা (মুদ্রা মিলতে হবে)।
- সব পদ্ধতি একটা `db.withTransaction`-এ, আর Undo থাকবে।
  `TransactionRepository.moveToTrash`/`restore`-ও `withTransaction`-এ যাবে (বাগ ১)।

### 8.6 টেস্ট (`FinanceV2Test`-এর মতো in-memory DB)
- সব মেলানো (তিন পদ্ধতি), আর Undo-র পরে ব্যালেন্স আগের মতো।
- শুধু ইতিহাস থেকে মোছার পরে ব্যালেন্স অপরিবর্তিত।
- সময় বন্ধ করার আগে ও পরে আজকের ব্যালেন্স সমান।
- অডিটের প্রতিটা ধরন ধরা পড়ে, আর "নিরাপদ ঠিক" করার পরে অডিট আবার খালি।
- বিক্রির সাথে due ও payment মোছা, তারপর ফেরানো।

---

## 9. বাস্তবায়নের ক্রম

| Phase | ভার্সন | কাজ | কেন আগে |
|---|---|---|---|
| 1 | 0.27.0 | §1 এর্লাম (A1-A6), §3 Share/Copy বাগ (S1-S6) | ব্যবহারকারী আটকে যাচ্ছেন, Force Stop লাগছে |
| 2 | 0.27.1 | §2 নামাজে ফোন মোড (P1-P6) | ফোন সাইলেন্টে আটকে থাকে |
| 3 | 0.28.0 | §5 ক্লিপবোর্ড (DB v10) + `ClipboardHub` সবখানে | নতুন বড় ফিচার; §3-এর কপি সমাধানও এর উপর দাঁড়িয়ে |
| 4 | 0.29.0 | §8 ফাইন্যান্স: অডিট, মেলানো, মোছার পদ্ধতি, অ্যাকাউন্ট মোছা | ডেটার নির্ভুলতা |
| 5 | 0.30.0 | §6 Vault: sections, FILE, keystore পড়া, ফিল্টার, OTP বোর্ড, জেনারেটর | |
| 6 | 0.31.0 | §4 Links: ফোল্ডার, normalize, থাম্বনেইল, প্লেয়ার (IFrame API, resume, PiP, মিনি প্লেয়ার, Media3) | |
| 7 | 0.31.x | §7 টাইমলাইনের কম্পোনেন্ট আর ৬টা জায়গায় প্রয়োগ | UI-র কাজ, অন্যগুলোর উপর নির্ভরশীল না; চাইলে আগেও হতে পারে |

প্রতিটা Phase-এর শেষে: unit test → `assembleDebug` → CHANGELOG ("What was built", "How to test") →
versionName → commit → push।

## 10. আগে থেকে নেওয়া সিদ্ধান্ত (আবার জিজ্ঞেস করবে না)
- এর্লাম উত্তর না দেওয়া পর্যন্ত চক্রে বাজবে। বিরতি ডিফল্ট ৫ মিনিট।
- ফোন মোড: শুরুতে "বেশি চুপ যেটা সেটাই থাকবে"। শেষে জেনারেল। দেরিতে ধরা পড়লে শুধু মোড অপরিবর্তিত থাকলে।
  সময় জামাত-ভিত্তিক (আগে ১০, পরে ২০)।
- ক্লিপবোর্ড: ডিফল্ট "নিজে সেভ", ৩০ দিনে মোছে, সর্বোচ্চ ৫০০, পিন কখনো মোছে না, সিঙ্ক হয় না, sensitive কখনো না।
- Links-এর ফোল্ডার = `LINK_FOLDER` রেকর্ড আর `parentId`। ট্যাগ থাকছে।
- Vault: sections আইটেমের ভেতরে, links থাকছে শেয়ার করা জিনিসের জন্য। keystore ফাইল এনক্রিপ্টেড ফাইলে।
- ফাইন্যান্সে মোছার ডিফল্ট: "মুছুন, ব্যালেন্সও ফিরবে"। মেলানোর ডিফল্ট: সমন্বয় এন্ট্রি।
- Accessibility service বা নিজস্ব কীবোর্ড দিয়ে ক্লিপবোর্ড পড়া হবে না।
