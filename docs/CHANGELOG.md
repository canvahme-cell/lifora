# Changelog

## YouTube and Facebook links: real titles, pictures and videos in the app (version 0.48.0)

### What was fixed
- **Facebook links get their title, page name and picture.** Facebook shows a phone browser only its login page, so
  Lifora now reads it the way BackTune does (as a desktop browser) and, when a page still hides behind the login, asks
  Facebook's public embed player. Share links (facebook.com/share/…, fb.watch) are followed to the real video or post.
- **Facebook videos play in Lifora's own player** (HD on Wi-Fi, SD on mobile data), with speed, ±10 seconds and "goes on
  from where you left it". When Facebook gives no video file, its embed player opens; then "Open in Facebook".
- **Only the video you copied:** a reel's page also carries the next reels, and a deleted video's page only other people's.
  Title, length, picture and file are taken from the one that was asked for, or left empty. A written post is named by its
  first words, with who wrote it below.
- **Bangla titles** from Facebook showed as codes (&#x9ac;…), titles were cut at an apostrophe ("Don't miss" → "Don"),
  "Facebook – log in or sign up" was taken for a title, and Facebook's pictures never loaded (a wrong address). Fixed.
- **A title that could not be read is read later:** saved offline, or Android stopped Lifora as the share sheet closed.
  It is tried again once there is internet, a few times more if the site fails, and when you open Links. Links saved
  earlier without a title or picture are repaired the same way. Your own titles are never changed.
- "Read details again" without internet no longer wipes the picture and description, and a link pinned or moved while its
  page is being read keeps that.

### What was added
- **Preview of a copied link:** the clipboard, the capture sheet and "Saved to Links" show a YouTube or Facebook link's
  title and picture. Only these two sites are asked; other links are never opened by themselves (they may be private or
  work only once).
- A link that does not play here (a post, a page) shows its picture large on its page; tap it to open the site.

### Still not possible
- Private, friends-only and some group posts, photos, and the front page of a profile, page or group: Facebook shows them
  only to people who are logged in.
- A few public Facebook videos and posts come without a picture: the title shows, with an icon in place of the picture.
- YouTube videos whose owner does not allow playing inside other apps: title and picture show, and "Open in YouTube".

### How to test
1. Share a public Facebook reel to Lifora: "Saved to Links" shows its title and picture. Open it: it plays here.
2. Copy a YouTube link, open Clipboard: its title and picture are under the address.
3. Turn the internet off, share a YouTube link, turn it on again: within a minute or two the title is there.
4. Open Links: older Facebook links without a title or picture get theirs.

## A new one, or one you have; recharges and packs (version 0.47.0)

- The assistant's "+" asks for a project, task, call, note, idea, journal, document, belonging, medicine, health record,
  product, loan, bill, invoice or account: a new one, or one there is? An existing project takes a task, a note or an idea;
  text can be added to a record (with Undo), a task ticked off, more lent to the same person, and anything opened or
  changed. With nothing there yet it goes straight to a new one. Expense, income and transfer open their card at once, with
  "Change an earlier one" under it.
- Fixed: a mobile recharge paid with bKash was not caught ("recharge" was read as a "charge", a fee), and "your recharge
  request has been received" counted as income.
- Recharges and packs are also read from the phone companies' apps (MyGP, MyBL, My Robi, My Airtel) and their SMS, card
  purchases from the bank's SMS. The company's word and the wallet's message of the same payment are one entry.
- When the company does not say what was paid with, the pop-up asks; a pack bought with the SIM's own balance can be left out.
- A payment shows who was paid, and recharges, packs and known billers get their category.
- Adverts and failed payments are no longer taken for money that moved.

## Done for good (version 0.46.0)

- The alarm card of a task that keeps reminding or repeats, and of a medicine, has "Done for good". After a second
  question the task is done with no next one, or the medicine reminds no more. Nothing is deleted.
- A task done, deleted or switched off inside Lifora is silent at once: its repeats, its "later" and its ringing stop.
- More places like the crash of 0.44.0 (something remembered behind an "and") are gone from the capture window.

## One transaction comes once, and the AI knows the projects (version 0.45.0)

- Captured money: the transaction id (TrxID / TxnID) is now remembered for good (the last 3,000, and those in Finance
  and the Inbox). The same id never opens the pop-up or an entry again, however late or often the message comes.
- An SMS, the app's notification and the screen telling of the same payment at the same moment are taken one after the
  other and become one entry. Without an id, the same words, or the same amount from another source, count as the same.
- What may be the same but is not certain stays in the Inbox, marked, with a silent notification: no second pop-up.
- Two different ids of a wallet are two transactions, also with the same person and amount (one was dropped before).
- Saving checks the id again, so the pop-up, its notification and the Inbox together cannot add it twice.
- Received money is income, also "Cash In" or when the message advertises "Add Money". Transfer is one tap away.
- "Ref" typed by the sender is no longer taken for a transaction id, and long bank ids are read whole.
- The assistant, the Inbox and quick capture know the Projects section: open a project by itself, add tasks, notes and
  ideas to one, and ask how one stands. A project's name alone no longer brings up the Vault.

## The AI window no longer crashes when Lifora unlocks (version 0.44.1)

- Fixed: the AI's window over other apps crashed when Lifora was unlocked, or locked, while it was open. Just after a
  start it counts as locked for a moment, so this could happen without the app lock too.

## One window for the AI (version 0.44.0)

- The floating button, inside Lifora and over other apps, is now the AI's: tap to open its window, to speak or type. It
  listens at once and ends by itself after a silence (Settings → Voice and AI button: 1.5 to 5 s, or never).
- What the AI is sure of is saved without a tap and shown as "added", with Edit and Undo. A yes is still needed for a
  password, a transfer, a phone lock, a change to something there, a new project, account or business, a loan to someone
  not known yet, and whatever the AI marked as unclear. "Save by itself when sure" turns it off.
- "+" lists everything that can be added, the most used first. The common ones open as a card in the window itself.
- The history is in the same window: what was just added (with Undo) and the earlier talks.
- Closing the window loses nothing (`AssistSession`): the AI goes on, words being said become text, cards and questions
  wait, and a dot on the button says so. If the phone closes Lifora, the talk and the text come back from encrypted
  storage. A password is only kept in memory, for ten minutes at most.
- Fixed: on a slow phone the money pop-up could miss that a second message had made it a transfer.
- Fixed: two texts of the drawing and clipboard features were replaced by others of the same name in another module.

## The pop-up for captured money (version 0.43.0)

- Expense, income or transfer, both accounts (or the category), the business and saving: all in the pop-up itself. The way
  the money went is shown from → to; a tap on either end opens its choices under it, the most used ones first.
- What is certain is filled in (`CaughtMoney`): the only account of that sort, cash for a cash out, the account the last
  transfer went to. With two banks it asks which. "Cash out", "cash in" and "add money" start as a transfer.
- A second message about the same money while it is open turns it into a transfer. Another payment waits behind it.
- If it cannot be saved the pop-up says so and stays; before, it closed as if it had been saved.

## Lifora helper: the Accessibility features (version 0.36.0)

### What was built
- **Settings → Accessibility helper** (also from Clipboard settings): whether Lifora's helper is on, a plain
  explanation of what it reads and what it never reads, the button to Android's Accessibility settings, and — when
  Android says **"Restricted setting"** (Lifora was installed from a file) — the exact steps (App info → ⋮ → Allow
  restricted settings) with a button to App info. Nothing tries to get around Android's safety step.
- **Each feature has its own switch, all off at first.** With every switch off the helper does nothing.
  - **Save every copy:** what you copy in any app (a "Copy" button, the text-selection menu's Copy, Android's "Text
    copied" message or an app's "Copied" toast) goes into Lifora's clipboard by itself. A see-through screen opens for
    a blink to read it (Android lets only the app in front read the clipboard), so Android shows "Lifora pasted from
    your clipboard" — that message cannot be hidden. Lifora's own copies, sensitive copies and the same copy twice are
    skipped.
  - **📋 paste button:** in any app, a small 📋 button shows just above the field you are typing in — with any
    keyboard, Gboard too. Tap it, pick a clip (pinned first), and it goes in at the cursor (over selected text). Never
    on password fields.
  - **Accessibility button shortcut:** Android's Accessibility button (floating button, gesture or volume keys) opens
    Lifora's quick sheet: quick capture, voice note, **save the page open in the browser to Links** (Chrome, Brave,
    Edge, Opera, Kiwi, Firefox, Samsung Internet), **summarize / translate this screen** (with "AI on the screen"),
    and the clipboard.
  - **Instant focus blocking:** during a focus session with "Block apps" on, a blocked app is covered the moment it
    opens — without Usage access or Display over other apps (the Focus screen says "Ready" when the helper does it).
  - **Prayer time:** apps you choose are closed (or you only get a reminder, as you choose) during the prayer
    (jamaat) windows of Prayer settings.
  - **Habits done by app time:** link a habit to an app and minutes (e.g. Quran app, 10 min); time in that app today
    ticks the habit by itself. Only linked apps are timed; the screen going off stops the count.
  - **bKash / Nagad payments:** a successful payment screen goes to your Inbox once (by its transaction ID) with a
    notification "Add as expense?" (or income); nothing goes into Finance without you.
  - **AI on the screen:** in the shortcut sheet, summarize or translate the screen you are on. The screen's text is
    read only when you press the button and goes only to the AI you set up.
  - **🔐 Vault fill:** where autofill does not work, a 🔐 button by password fields lists the matching logins from your
    unlocked vault (by app, or by site in a browser) and fills username and password. Locked vault → Lifora opens to
    unlock it.
- Privacy: password fields are never read, Lifora itself is ignored, nothing seen on screen is kept or logged, and
  nothing is sent anywhere except the screen text you ask your own AI about.

### How to test
1. Settings → Accessibility helper → "Turn on in Android settings" → agree → turn on "Lifora helper". If Android says
   "Restricted setting": follow the steps on the page, then turn it on.
2. Turn on "Save every copy", copy a message in WhatsApp/Messenger/Chrome: it shows in Lifora's clipboard.
3. Turn on "📋 paste button", tap a text field in any app: 📋 shows above it; tap it, pick a clip: it is typed in.
4. Turn on the shortcut and, in Android's Accessibility settings, "Lifora helper shortcut". On a page in Chrome press the
   Accessibility button → "Save this page to Links".
5. Start a focus session with "Block apps" on, open Facebook: covered at once.
6. Prayer time: choose apps and "Close them"; during a jamaat window opening one goes back home with a message.
7. Habits: link a habit to an app for 5 min, use the app 5 min: the habit is ticked.
8. bKash/Nagad: after a Send Money, the Inbox has the payment and a notification asks to add it.
9. Vault fill: unlock the vault, open an app's login screen, tap 🔐 by the password field, pick the login.


## Fix: the clipboard keyboard crashed when Android closed it (version 0.35.1)

### What was fixed
- Lifora crashed ("Unable to stop service ClipKeyboardService … State is DESTROYED") when Android stopped the
  clipboard keyboard, e.g. after switching back to Gboard. Android's own clean-up now runs first, and the keyboard
  ignores any late call after it has been closed. A test now does exactly what the phone did.

### How to test
1. Turn on the Lifora clipboard keyboard, switch to it in any app, paste a clip, switch back to Gboard, repeat a few
   times, and turn the keyboard off in Android settings: no crash.

## Paste your clips anywhere: the Lifora clipboard keyboard (version 0.35.0)

### What was built
- **Lifora clipboard keyboard:** in any app's text field, switch keyboards (the keyboard button in the bottom
  corner, or the globe key) to **Lifora clipboard**: your saved clips show where the keys were — pinned, links,
  numbers, text — and **tapping one types it into the field**. Your usual keyboard comes back by itself (can be
  turned off). It also has ⌫, space and ↵ (the field's own Search / Send when it has one).
  - It only puts your saved clips in. It never reads the phone's clipboard and has no letter keys, so it cannot see
    anything you type.
  - Turn it on once: Clipboard settings → "Paste anywhere: clipboard keyboard" → Turn it on (Android's keyboard
    settings open); it shows ✓ when it is on, and "Switch keyboard now".
- **"Paste from Lifora" in the text-selection menu:** select text in any field → ⋮ → Paste from Lifora → choose a
  clip: the selection is replaced by it, without opening Lifora.
- The clipboard screen's ⓘ explains the three ways to paste elsewhere (keyboard, selection menu, notification).

### How to test
1. Clipboard settings → Turn it on → enable "Lifora clipboard" in Android's list, go back: "✓ Turned on".
2. Open WhatsApp, tap the message box, tap the keyboard button → Lifora clipboard → tap a clip: it is typed in and
   your keyboard comes back.
3. In any note, select a word → ⋮ → Paste from Lifora → tap a clip: the word is replaced.

## The last pieces of the plan: safer YouTube bridge, AI folders, clipboard over any app, delete several entries (version 0.34.0)

### What was built
- **Safer YouTube player:** the player page talks to Lifora through a channel only Lifora's own page can use;
  YouTube's frame inside it gets nothing (on phones without that feature the old bridge stays, reading only numbers).
- **Links:** "✨ Suggest a folder" on a link's page asks your AI which of your folders fits (only folder names and the
  link's own details are sent); the link's folder can be changed right there. **▶ on a list row** plays a video
  straight in the small player without opening it. **Export links** writes every link, by folder, as a bookmarks file
  any browser can import (and Lifora's own import reads it back exactly).
- **Clipboard over any app:** the clipboard notification's "History" opens your clips as a sheet over whatever app
  you are in — search, tap one to copy it and you are back; "Open in Lifora" for the full screen.
- **Check the books:** overpaid dues open the due, a missing rate opens Rates, cash below zero opens Match balances,
  and "Export first" before closing old history now exports the CSV.
- **Delete several entries at once:** long-press entries in Transactions to choose them, then Delete with the same
  choices; and a third choice everywhere: **only remove, into the opening balance** — the balance stays and nothing
  new is added to history. One Undo.
- **Vault:** an App / Project item shows "Project at a glance" — its parts by Production / Staging / Dev, files kept
  and dates running out.

### How to test
1. Links → ▶ on a YouTube link: the small player starts; open the link: it goes on in the page.
2. Make folders "Cooking" and "Islamic", open a recipe video → ✨ Suggest a folder → "Move to Cooking?".
3. Turn on the clipboard notification, open WhatsApp, pull down → History → tap a clip, paste in WhatsApp.
4. Transactions → long-press two entries → Delete → "Only remove, into the opening balance": the balances stay.

## Health schedule tab and log book, medicine cards, prayer history on the timeline, pinned clips widget (version 0.33.1)

### What was built
- **Health → 🗓 Schedule tab:** the day's doses on the timeline (moved here from the medicines tab) and a **Log
  book** — the last two weeks of answered doses on the same rail (taken green, skipped grey), newest first, with who
  each was for. A medicine's own page shows its latest answers on the rail too.
- **Medicine cards, redone:** name with a status chip (taking / finished), the amount, "⏰ 8:15 PM | twice a day",
  "📅 ongoing" or the last day, stock, and ✏️ open / 🗑 remove (with a question first; it goes to Trash).
- **Prayer history on the timeline:** earlier days show each prayer as prayed or missed from what you ticked, and
  the week strip has a dot on days with prayers ticked.
- **Agenda Day view:** dots on the week strip for days with something on them.
- **Pinned clips widget:** up to five pinned clips on the home screen; tap one to copy it, tap the title for the
  clipboard. It updates when you pin, reorder or edit clips.
- **Pinned clips in your own order:** drag the ≡ handle on a pinned clip.
- The share sheet's "start fresh with the new text" rule and how shared text is read now have unit tests.

### How to test
1. Health → 🗓 Schedule: yesterday on the strip shows missed doses; below, the log book lists today's answers.
2. Prayer → pick yesterday on the strip: ticked prayers show "Done", the others "Missed".
3. Add the "Lifora pinned clips" widget, pin two clips in More → Clipboard, drag one above the other; tap a clip on
   the widget: "Copied".

## Links: keep watching anywhere, play media files, read pages offline, a watch queue, folders in folders (version 0.33.0)

### What was built
- **Keep watching while you move around:** a video keeps playing when you leave its page — it moves to a **small
  player** above the bottom bar (picture, title, pause / play, close; tap to go back). Leaving Lifora while it plays
  opens **picture-in-picture**. YouTube still stops when Lifora is hidden without picture-in-picture (YouTube's
  terms do not allow playing with the screen off).
- **Media files play in Lifora's own player** (ExoPlayer): links straight to mp4, webm, m3u8 (live), mp3, m4a and
  similar, and Google Drive direct downloads. They keep playing in the background with **notification and
  lock-screen controls**, and remember where they were like YouTube does. Speed and ±10 seconds work for both.
- **Watch queue:** with "Watch later" chosen, the list is in queue order with ↑ ↓ to arrange it; a watch-later
  link's page has **Next in queue**.
- **Reader mode:** "📖 Read" shows a page's article with its paragraphs, read once and kept, so it can be read
  offline.
- **Stars and pin** on a link's page (★ 1–5, tap again to clear).
- **Folders in folders and colours:** choose a folder's colour and the folder it sits in; a folder shows the links of
  its own folders too, and its sub-folders appear in a row under it (↑ goes back up).

### How to test
1. Open a YouTube link, start it, go back: the small player keeps playing above the bottom bar. Press Home: it goes
   on in picture-in-picture.
2. Save a link to an .mp3 file, play it, lock the phone: it plays on with controls in the notification.
3. Watch later → move a link up with ↑; open the first and tap "Next in queue".
4. Open an article link → 📖 Read; turn on airplane mode and open it again: it still reads.
5. New folder "Islamic" inside "Learning" with a green colour: choosing "Learning" shows both folders' links.

## Vault: expiry reminders, earlier values, sections from linked items, saved filters (version 0.32.0)

### What was built
- **Expiry reminders while the vault is locked:** 30 days before a renewal, API-key expiry or certificate end date,
  "🔐 2 vault items expire soon — the first on 12 Jan". Only each item's id and date are kept outside the encrypted
  vault (never a title or value), so the notification names no item; tapping it opens the Vault. Each date is
  reminded once.
- **Earlier values:** when a password, PIN, key or 2FA setup changes, its last five values are kept with the item
  (encrypted like the rest); the detail page shows "Earlier values (n)" with dates and copy.
- **Make a linked item a section:** in the editor, under a linked item, "Make it a section of this project"; its own
  item goes to Trash when you save (and can be brought back).
- **Dev / Staging / Production** on each section, shown beside its name; **duplicate** a section (e.g. staging from
  production) and **duplicate a whole item** from its page.
- **Swipe right on an item** in the vault list copies its main password / PIN / key (sensitive, cleared after 30 s)
  without opening it.
- **Saved filters:** choose chips, "Save filter", name it; it shows as 🔖 chip for one-tap use (✕ removes it).
- **Vault files travel with vault backups:** the encrypted package now carries the vault's files (keystores…),
  still encrypted; importing on another phone (another password) re-encrypts them there.
- **Finance:** restoring an entry from Trash whose account was removed also brings the account back.

### How to test
1. Add an API key with an expiry date 20 days away, lock the Vault; the next daily check shows the reminder.
2. Change a password twice, open the item: "Earlier values (2)".
3. Vault list → choose "Passwords" + "Weak" → Save filter "Fix soon"; clear; tap 🔖 Fix soon.
4. Export a vault backup with a keystore file, import it on another phone: Read keystore works there.

## One timeline everywhere: a week strip and a day rail in six places (version 0.31.1)

### What was built
- **A shared timeline** (`core/ui/Timeline.kt`), used the same way everywhere:
  - **Week strip:** seven rounded day pills (day letter and date) from Saturday; the chosen day filled, a dot under
    days with something on them, Friday tinted, today outlined. Swipe sideways or use the arrows for another week,
    tap the month for any date, "Today" to come back. Day names and digits follow the app's language.
  - **Day rail:** a node per entry — next (blue clock, gently pulsing unless motion is reduced), coming (grey),
    done (green tick), missed (red), skipped (grey dash) — joined by a line, with a red **Now** line. Cards show the
    time big, the name bold, details small and a status chip in words (not only colour); the next one has a blue
    border and is scrolled into view. Cards can carry quick buttons and swipe actions.
  - The status rule (`RailMath`): done and skipped stay so; the first entry still to come and not done is **next**;
    later ones are coming; past ones not done are missed (doses get their grace time).
- **Where it is used:**
  1. **Health → Schedule:** the family's doses for any day, with who each is for; **Taken / Skip** by button or swipe;
     past days show missed doses in red.
  2. **Agenda → Day:** a new Day view beside the list, everything on that day (tasks, doses, habits, prayers,
     money) with Done right on the card.
  3. **Habits:** the day's habits on the rail at their times, the rest under "Any time"; tick by button or swipe.
  4. **Prayer:** each prayer's start, azan, time to leave and jamaat, and the quiet-phone window, for any day; today's
     prayers you ticked show as done.
  5. **Life Timeline:** the chosen day's entries under the month heatmap on the same rail (income green, spending
     red).
  6. **Finance → Transactions:** a 🕒 Day switch shows each day's entries as a rail (money in green, out red).

### How to test
1. Health → Schedule: pick yesterday on the week strip; a dose you did not answer shows "Missed". Swipe today's next
   dose right: it becomes "Done".
2. Agenda → 📅 Day: today's items with the Now line; tap Done on a task.
3. Prayer: the day rail shows azan and jamaat; swipe the week strip to next week.
4. Switch the app to Bangla and dark theme: day names, digits and chips stay readable.

## Links: folders and rules, one copy of each link, pictures, a YouTube player that remembers where you were (version 0.31.0)

### What was built
- **Folders:** make folders (name and emoji), tap one to see its links, long-press or "Edit folder" to rename or
  delete it (its links stay). Long-press links to choose several → **Move to folder**, share or delete. When the
  chosen links are from one site: **"Always put links from this site here"** — later links from it go there by
  themselves, and the ones already saved move too. Tags stay as labels.
- **Kinds worked out from the address:** YouTube, Facebook, other videos, articles, PDF, shopping, code, documents
  and news, as chips (only those you have), plus Watch later and Videos. Order by newest, oldest, title, site or
  not seen first; pinned links stay on top.
- **Each link once:** links are compared without tracking bits (utm_…, fbclid, si…), without www. / m. and with
  every form of a YouTube video the same (youtu.be, watch?v=, shorts). Sharing a link again brings the saved one
  back to the top and says "Already saved". Links saved before this get their key the first time Links opens.
- **Pictures:** the page's picture (or a YouTube thumbnail) beside each link, kept on the phone after the first
  time; a bar shows how much of a video was watched.
- **Swipe:** right = watch later, left = delete with Undo. Pin, open, copy, share and read again stay as buttons.
- **The YouTube player** now uses YouTube's player API: a video that may not play inside apps is recognised at once
  with **Open in YouTube**; it **goes on from where you left it**, the place is kept every 5 seconds, and at 90% it
  counts as watched (a course's part +1). Speed 0.5×–2×, 10 seconds back / forward, next in a playlist. Other
  sites' players that have not loaded after 15 seconds offer the site's own app.
- **Add several links at once** (pasted together, each saved once) and **import bookmarks** from a browser's
  exported bookmarks file (Chrome / Firefox HTML).

### How to test
1. Share the same YouTube video twice (once as youtu.be, once as youtube.com/watch?v=…): one link, "Already saved".
2. Links → 📁+ → "Cooking". Long-press two links → Move to folder → Cooking, tick "Always put links from … here".
   Share another link from that site: it lands in Cooking.
3. Play a YouTube video for a minute, go back, open it again: it goes on from there; the list shows the bar.
4. Open a video whose owner blocks embedding: "This video does not play inside other apps" + Open in YouTube.
5. Swipe a link left, then Undo.

## Secure Vault: sections inside an app, keystores read for you, instant filters, all 2FA codes in one place (version 0.30.0)

### What was built
- **Sections inside an item:** an App / Project item gets **+ Add section** — Upload key, App signing key, Firebase,
  Play Console, App Store, Database, API keys, Hosting / server, Domain or your own. Each section is a card that
  folds, with its own fields (add, rename, move, remove), and sections can be moved or **made their own item**
  (then linked). Guidance: what belongs to this project goes in its sections; what several projects share (one
  GitHub account) is its own item, linked. Search finds section names and file names, never secret values.
- **Files in the vault (FILE field):** choose a keystore (.jks / .keystore / .p12) or a service-account JSON; it is
  kept **encrypted with the vault key** (AES-GCM) in Lifora's own files and shown by name and size. **Save as…**
  writes it out, and each export is in the item's history.
- **Keystores read for you:** **Read keystore** opens a PKCS12 keystore with the keystore password beside it and
  fills in the alias, **SHA-1, SHA-256** and the certificate's **end date**. A JKS keystore (Android cannot open
  those) is recognised, with a **Copy the command** button for `keytool -importkeystore … -deststoretype pkcs12`.
- **Copy for your project** (signing key items and sections): `keystore.properties`, Gradle `signingConfigs`,
  **GitHub Actions secrets** (with the keystore as base64), SHA-1 and SHA-256 — all copied as sensitive.
- **Instant filters:** two views — **Items** and **Fields** (every password, PIN, key, 2FA and file as its own row:
  item · section · field, hidden value with show and copy). Filter chips that combine: passwords, PIN, API keys /
  tokens, 2FA, signing keys, cards, Wi-Fi, URLs, notes, ★ favourites, **weak**, **reused**, **over a year old**,
  **expire soon** (expiry, renewal and certificate dates within 60 days) and **recently used**; order by name,
  changed or used.
- **Security check card** on the vault home: how many items have weak or reused passwords and how many expire
  soon; tapping one opens that filter.
- **All 2FA codes** in one sheet (🛡 at the top), each counting down, one tap to copy.
- New signing-key items get a keystore file field and a "valid until" date; older items keep their fields.

### How to test
1. Vault → new App / Project → + Add section → Upload key → Choose file (a .p12) → type the keystore password →
   Read keystore: alias, SHA-1, SHA-256 and the end date are filled in. Save, open it: "Copy for your project".
2. Choose a .jks file instead: the message offers the keytool command to copy.
3. Vault home → Fields → chips "Passwords" + "Weak": only weak passwords are listed.
4. Two items with the same password: the security card says "2 reused"; tap it.
5. 🛡 at the top: every 2FA code with its countdown.

## Finance: match every balance in one tap, check the books, delete the way you mean (version 0.29.0)

### What was built
- **⚖️ Match balances** (Finance → Accounts): every account's balance in Lifora next to the **real balance** you
  type, with the difference in colour and a summary ("3 accounts differ by ৳1,250 in all"). Each difference is
  fixed your way: **a correction** (default; kept in history, never income or expense), **a new opening balance**
  (for a wrong start; past reports change) or **a forgotten income / expense** (counted in profit and loss).
  **Match all** does them together in one step, with **one Undo**.
- **🩺 Check the books** (Finance → Accounts): finds an entry whose account is gone, a sale or loan entry whose due
  is in Trash (or the other way round), a due payment without its money entry, a repayment without its payment,
  dues paid more than their amount, possible duplicates (same type, account and amount within two minutes), an
  entry in a currency without a rate, cash or mobile money below zero, and transfers to the same account. Each has
  its fix (move to an account, to Trash, bring back, remove the payment, keep one); **Fix the safe ones** does
  those that lose nothing in one tap, with Undo.
- **Delete the way you mean** (transaction editor): the dialog shows what goes with the entry (a sale's due and its
  payments), then **Delete, balance returns** (as before; 30 days in Trash) or **Only remove from history** — the
  balance stays as it is, kept by a correction (both accounts for a transfer). One Undo brings everything back.
- **Close old history** (Check the books): entries before 1 January of a year go to Trash and their effect moves
  into each account's opening balance, so today's balances stay the same; entries of dues still open stay. It
  offers an export first and can be undone right after.
- **Remove an account** (account editor): archive (as before), **to Trash with its entries** (can be brought back
  from Trash; transfers keep the other account's balance), or **move its entries** (and opening balance) to another
  account of the same currency first.
- **Safer deleting:** a transaction and its due now go to Trash and come back together in one database transaction,
  so they can never end up half deleted.

### How to test
1. Finance → Accounts → ⚖️ Match balances: type a different real balance for Cash and bKash, choose "Opening
   balance" for one, tap Match all: both show the real balance; Undo puts them back.
2. Add the same expense twice within a minute → 🩺 Check the books: "Possible duplicate" → Keep one.
3. Open a sale made on credit → Delete: it says the due goes with it; choose "Only remove from history": the cash
   balance does not change.
4. Account editor → Remove account → To Trash with its entries; open More → Trash: the account is there; restore
   it and its entries come back.

## Clipboard history: everything you copy, kept and one tap away (version 0.28.0)

### What was built
- **More → Clipboard:** what you copied, newest first, with **📌 pinned** clips on top and the rest under Today /
  Yesterday / This week / Earlier. Search, and chips by kind: links, phone numbers, OTPs, money, code, text.
  - **Tap = copy** again (it moves to the top); **swipe left = delete** with Undo; **swipe right = pin / unpin**.
  - **Long-press** to choose several: delete, pin, copy them together (one per line), share.
  - **Quick buttons by kind:** a link → Save to Links / Open; a phone number → Call / WhatsApp / Add contact; money
    → Expense / Income (the editor opens with the amount); text, addresses and code → Inbox / Note / Task; an e-mail
    → write; an OTP → copy just the code, with how long it is kept.
  - Edit a clip's text, give a pinned clip a name ("Home address"), move pinned clips up.
- **How copies get in** (Android lets an app read the clipboard only while it is open):
  - **Copies made in Lifora** (links, the assistant, ideas, numbers…) are kept straight away.
  - **Copies from other apps are saved when Lifora comes to the front** (or the floating sheet opens) — or, in
    "Ask first" mode, Lifora asks as before.
  - **"📋 Lifora clipboard" in the notifications** (turn on in its settings): **Save copied** and **History**; the
    expanded notification shows the last three clips (hidden on the lock screen).
  - **Quick Settings tile "Save copied"**, **"Keep in Lifora clipboard"** in the text-selection menu, **"Lifora
    clipboard"** in Share, and a **long-press on the voice bubble**.
  - The floating capture sheet shows the newest clips as chips to drop in with one tap.
- **Privacy:** sensitive copies (passwords, OTPs marked private, everything copied from the Vault) are never kept;
  text that looks like a password is skipped (setting, on by default); OTPs go by themselves after 10 minutes; the
  history stays on this phone (not synced) in the encrypted database; at most 10,000 characters a clip.
- **Settings → Clipboard:** history on/off; copies from other apps: save by itself (default) / ask first / off;
  delete by itself after 1 / 7 / **30** / 90 days / never (pinned never); keep at most 200 / **500** / 1000; OTPs go
  after 5 / **10** / 30 minutes; skip passwords; the notification; add the tile; delete all not pinned. Old and
  expired clips are removed once a day and when Lifora starts.
- Database version 10 (new local-only `clip_item` table, added automatically).

### How to test
1. Copy a sentence in Chrome, open Lifora → More → Clipboard: it is there. Copy the same again: still one clip,
   moved up.
2. Swipe it left: deleted; tap Undo: back. Swipe right: pinned at the top.
3. Copy "01712345678" somewhere, open Lifora: the clip shows Call / WhatsApp / Add contact.
4. Vault → copy a password, then open the Clipboard screen: it is not there.
5. Clipboard settings → turn on the notification. Copy text in another app, pull down the notifications and tap
   **Save copied**: "Saved to the clipboard history".
6. Select text in any app → ⋮ → "Keep in Lifora clipboard": saved without opening Lifora.

## Prayer phone mode: quiet once at the start, general once at the end, never stuck on silent (version 0.27.1)

### What was built
- **New rules for the phone mode around prayer**, exactly once each:
  - **At the start** of each prayer's window the chosen mode goes on, unless the phone is already quieter (the order
    is ringer on < vibrate < silent < Do not disturb): then it stays as it is.
  - **At the end** the phone goes **general** (ringer on, nothing blocked), whatever it was before.
  - **Nothing in between:** a mode you set after the prayer stays until the next prayer's window starts.
- **The window follows the jamaat:** from **10 minutes before** to **20 minutes after** the jamaat by default (5–30
  before, 10–45 after in Prayer settings). Without a jamaat time it runs from the prayer's start for the chosen
  minutes; Friday uses the Jumu'ah time. Windows that overlap become one. Other alarms that would ring during the
  prayer wait for the same window to end, so the phone and the alarms follow one schedule.
- **Never stuck on silent:** the end is handled by the window's own exact alarm, a second check two minutes later, a
  restart or time change, opening Lifora, every re-plan, and a 15-minute check that runs only while a window is on
  or one starts within two hours. When the end is noticed late, the phone goes general only if it is still in the
  mode Lifora put on; if you changed it meanwhile, it is left alone. Turning the setting off in the middle still ends
  the window that is on.
- **A quiet notification while it is on:** "🕌 Isha — silent until 8:20 pm" with **Make it general now**. If Android
  refuses to turn the ringer back on, the notification says so and offers Do Not Disturb access; it is tried again
  at the next check.
- **Safer planning:** a new plan is made before the old alarms are removed, so a failed plan no longer wipes every
  reminder; phone-mode alarms are kept apart from the 80-alarm limit. Phones that were in the old phone mode when
  updating are put back to general at the first check.

### How to test
1. Prayer → Phone mode: Silent, before 10, after 10. Set a jamaat a few minutes ahead. At (jamaat − 10) the phone
   goes silent and the "🕌 … silent until …" notification shows; at (jamaat + 10) it goes back to ringer on.
2. With the mode on Silent, turn Do not disturb on yourself before the window: at the start it stays DND (already
   quieter), and at the end the phone still goes general.
3. During a window, tap **Make it general now**: ringer on at once, and nothing changes until the next prayer.
4. After a window ends, silence the phone yourself: it stays silent until the next prayer's window.
5. During a window, restart the phone and wait past the end: within minutes of starting up it is general again.

## Alarms that can always be stopped and never get lost, a share sheet that always takes the new text (version 0.27.0)

### What was built
- **Every alarm can be stopped from three places:** its card, its notification and a banner at the top of Lifora.
  The azan, jamaat, leave, Sehri and Iftar cards now have **Stop**; prayer and jamaat cards also have **Prayed**.
  Force Stop is never needed.
- **Putting the card away does not answer it.** Back, Home or touching outside only hide the card; the alarm goes on.
  "Open Lifora" opens the app with the alarm still ringing, and the banner there can answer it (Done / Taken /
  Prayed, Later, Stop); tapping the banner brings the card back.
- **A swiped-away alarm notification comes straight back** until the alarm is answered (Android 14+ lets ongoing
  notifications be swiped).
- **An alarm nobody answers is not lost:** after its ring time it goes quiet, the notification says when it rings
  again, and it rings again after the gap — **3, 5 (default) or 10 minutes** (Settings → Alarms → "Not answered:
  rings again after") — until it is answered. After a restart, alarms still waiting ring again within a minute.
- **Several alarms at once:** the newest one makes sound, each keeps its own notification, and answering one stops
  only that one. The card says "2 more ringing" and shows the next one after each answer.
- **Share / "Add to Lifora" always takes the new text:** when the floating sheet was left in the background (Home
  instead of Done), a new share or text selection used to show the old sheet with the old result; now it starts
  fresh with the new text.
- **Saving a link is instant:** the link is kept at once and "Saved to Links" shows straight away; the page's title
  and details are read in the background, and closing the sheet no longer cuts that short.
- **"Copied text found" is not lost:** a copy counts as offered only once the question is really on screen (or
  answered), so a question that never appeared (locked, another sheet open) is asked next time. Phones that give a
  copy no time are recognised by a fingerprint of the copy. Text copied inside Lifora (also from the floating sheet)
  is never offered back.
- **Copy and Share say what happened:** "Copied" on Android 12 and older (newer versions show their own notice), and
  a message when sharing cannot open. Links' Copy and Share, the assistant's Copy, ideas and document numbers use
  one shared helper; sharing a link also sends its description when it has one.

### How to test
1. Settings → Alarms → Test alarm. Press Back: the sound goes on and Lifora's banner/notification can stop it.
   Swipe the notification away: it comes back. Tap Stop: it stops.
2. Set a prayer's "At the azan" to Alarm (or wait for one): the card has **Stop**. Do not answer: after the ring
   time it goes quiet, the notification says "Rings again at …", and it rings again after the gap.
3. Make two task alarms a minute apart. When both ring, the card says "1 more ringing"; tap Done on one — the other
   keeps ringing.
4. Share text to Lifora, press Home instead of Done, then share different text: the sheet shows the new text.
5. With mobile data slow or off, share a link: "Saved to Links" shows at once; the title fills in later.
6. Android 12 or older: Links → Copy shows "Copied".

## Habit reminders your way, Lifora's own chime, a much larger dua library you can check (version 0.26.0)

### What was built
- **A new way for reminders to ring: "Popup + short sound"** — the reminder card comes over the screen with
  **Lifora's own short chime** (a soft two-note sound, so you know it is Lifora). It plays on the notification
  volume, so silent and vibrate mode keep it quiet; not in quiet hours. The old choices stay: alarm (rings until
  answered), notification, silent. When the card is turned on for ordinary reminders too, the chime replaces the
  notification sound. Without "Display over other apps", Android shows the card as a full-screen notification.
- **Each habit chooses how its reminders ring** (alarm, popup + chime, notification, silent, or the default) in the
  habit editor; a dua habit's reminder shows how the dua begins.
- **Making a habit from the dua library now asks** for its times (the dua's own suggested times ready to tap, or any
  time with the smart clock) and how it should remind. Habits made from duas can be changed later like any habit,
  with the dua's suggested times one tap away.
- **The dua and zikr library grew from 28 to about 190**, in 17 groups: morning and evening, salah (opening, ruku and
  sujud, tashahhud, durud, qunut, after salam and the adhan), sleep, daily zikr, **duas from the Quran**, distress
  and worry (including istikhara), forgiveness, illness and death (visiting the sick, ruqyah, janazah, graves),
  family and children, with others, wudu, food, clothing, home, mosque, travel, and rain, wind and the moon. Each has
  the Arabic, how to say it in Bangla letters, its meaning in Bangla and English, its source and, where a hadith
  states one, its **virtue (fadilah)**.
- **Every reference opens inside Lifora**: each hadith on sunnah.com by collection and number, each ayah on
  quran.com, in a page with a button to open it in the browser; plus **"find on sunnah.com by its Arabic"** for any
  dua, so it can be checked by its text even where a numbering differs.
- **"I read the reference and checked it"**: nothing is marked checked until you have read the reference and
  confirmed it; the date is kept, it can be undone, and the library shows how many you have checked and can show
  only those not checked yet. Search the library by name, meaning, source or words.

### How to test
1. Habits → a habit → edit → add a time → How it rings → Popup + short sound. At that time the card comes up with a
   short chime (in normal ringer mode).
2. Habits → Library → open "Ayatul Kursi after each salah" → Make it a habit: pick times and "Notification".
3. Open any dua → tap a reference (e.g. "সহীহ বুখারী ৬৩০৬ ↗"): the hadith opens inside Lifora. Compare it, then tap
   "I read the reference and checked it"; the card shows ✅, and the count at the top goes up.

## A premium document Vault with sharing, a smart 12-hour clock everywhere, your own medicine guide (version 0.25.0)

### What was built
- **Document Vault, redesigned:** a summary card (documents kept, expiring soon, expired), search, filters by type
  with counts, and the documents as cards in two columns with their first picture, type sign and colour, expiry
  and number of files; soon-expiring and expired ones first.
- **A page for each document:** a card in its type's colours with the number hidden until shown (and a copy button
  that tells Android 13+ it is sensitive), issue and expiry dates with a bar for time used, pictures to swipe
  through and open full screen, the renewal checklist, notes and files.
- **Share a document:** as **one PDF** (details on the first page, then every picture and every page of its PDF
  files), **all its files as they are**, or **only the details**; the full number only when switched on. Any single
  picture can be shared from full screen (in every section's picture viewer too). The sheet reminds that shared
  copies are not encrypted; the copies are cleared at the next start.
- **The Vault's lock now covers each document and its editor** (opened from search too); once unlocked, its
  documents open without asking again until you leave the Vault or are away for 30 seconds.
- **Smart clock everywhere a time is chosen** (task times, medicine reminders, habits, prayer azan / jamaat,
  notification times, doctor appointments, class routine): 12-hour dial or typing, **the time said or written in
  words** ("রাত সাড়ে ৯টা", "8:15 pm"), ready times for the part of the day (for medicines: empty stomach, after
  breakfast, lunch, dinner, bedtime), "in 15 min / 1 h" for reminders, ±5 minutes.
- **Medicine reminder times are chips** ("⏰ 8:30 AM") instead of typed "08:00, 20:00"; times show 12-hour across
  Health and Habits.
- **Medicine guide: add your own** health tips and medicines (group, brands, use, how it works, cautions, ℞), shown
  first and marked "Mine", searchable, shareable, with files and links to tasks, notes or medicines.
- **Health tips from anywhere:** in every "Where to?" (Inbox cards, shared text, copied text, the capture sheet) there
  is now **Health guide**, and Lifora suggests it by itself for text that reads like a health tip; the link it came
  from is kept as its source.

### How to test
1. Vault: add a passport with two photos and a scanned PDF; the card shows the first photo. Open it → Share → one
   PDF: the PDF has the details, both photos and the scanned pages.
2. A medicine → reminders on → Add time: the smart clock; tap "After dinner", or write "রাত সাড়ে ৯টা". The chip
   shows 9:30 PM.
3. Share a health article's text from a browser to Lifora: "Where to?" suggests Health guide; add it and find it
   first in Health → Medicine guide → Health tips.

## Prayer widget with all three times, a quieter app lock, vaults that always ask (version 0.24.0)

### What was built
- **Prayer widget: start, azan and jamaat for every prayer.** At its usual size each column shows the prayer, when
  it starts, then "আ" (azan) and "জা" (jamaat); made taller, it becomes a neat table (শুরু · আজান · জামাত) with the
  next prayer's row highlighted. Friday's Dhuhr shows as Jumu'ah with its own jamaat. New widgets start tall.
- **What's coming widget follows the prayer setting at once:** prayers show in it only while the 🕌 switch on the
  What's coming page is on (and prayer times are on in Prayer); turning it off or on updates the widget right
  away instead of at its next half-hourly refresh. Changing prayer settings redraws the prayer widget at once too.
- **App lock: longer choices** — after 1 hour, after 4 hours, or **once a day** (the first time you open Lifora each
  day). The choice now also holds when Android closes Lifora in the background; a start after a crash still asks.
  Setting the phone's clock back always locks.
- **Private places always ask, whatever the app lock waits:** the **Secrets vault locks as soon as you leave it**, so
  opening it again needs the fingerprint or master password; the **document Vault** and **locked notes** ask each
  time they are opened, and hide again and ask when you come back to Lifora after 30 seconds or more away.

### How to test
1. Add the Lifora prayer widget: it shows the start, azan and jamaat of all five prayers; make it taller to see the
   table, shorter for the columns. Change a jamaat time in Prayer: the widget changes at once.
2. Add the What's coming widget, then turn 🕌 off on the What's coming page: prayer times leave the widget at once.
3. Settings → Security → Lock again after → Once a day. Leave and reopen Lifora: no PIN; the next day it asks once.
4. Open Secrets, unlock, go back to Settings, open Secrets again: it asks again. Open a locked note, leave Lifora for
   a minute, come back: the note is hidden and asks for the fingerprint.

## Voice commands from anywhere, one start sound, a livelier voice sheet (version 0.23.0)

### What was built
- **No more beep at every pause.** On Android 13+ the recognizer keeps one long session and sends each sentence as
  it ends, so it never restarts at a pause. Phones that can't do that restart as before, but Google's start sound
  is muted for that moment (only in normal ringer mode, never while music plays; the sound is always put back).
  Settings → Voice → "Start sound only once" turns this off. Words are no longer lost in the gap between rounds.
- **A new voice sheet:** a microphone orb that grows with your voice, a moving sound wave, a timer, a ring that
  counts down the last 30 seconds before it stops by itself, words appearing live (the words still coming in grey),
  a rotating "try saying…" example, and a light buzz at the start, at each sentence and at the end.
- **Fix: words were doubled** when the text was edited while the mic was listening. Tapping the words now stops
  listening first, then they can be corrected; "Say more" goes on after them.
- **Each sentence can be undone** (↶) and, when the recognizer was unsure, **swapped for its other guess** in one tap.
- **Spoken numbers become digits:** "সাড়ে তিনশো টাকা" → ৩৫০ টাকা, "দুই হাজার পাঁচশো" → ২৫০০, "কাল সকাল নয়টায়" →
  ৯টায়. Ordinary words ("এক বন্ধু", "একটা কথা") are left as they are.
- **Lifora learns your corrections:** a word you correct by hand twice is fixed by itself after that
  (Settings → Voice → Learned corrections, which can be forgotten).
- **Leans towards your own names and categories** (Android 13+), **Bangla and English in one sentence** ("Auto",
  Android 14+), and **offline listening** with the phone's own Bangla model where it has one (Settings → Voice shows
  whether it is there and can start the download).
- **Floating microphone** on the main screens: tap to open the voice sheet, **hold to talk** (let go to finish, like
  a voice message), drag to move it to either side. What you said opens as a **voice command**: Lifora's suggestion
  ("Expense · ৳50 · Transport") shows while you speak, then you check it and add it, or keep it in the Inbox.
- **✨ Arrange with AI** in every capture review (when an AI account is set up), and optionally **by itself for
  voice commands Lifora is unsure of** (Settings → Voice, off by default; it uses your AI key and you still confirm).
- **Say the result aloud** after a voice command ("যোগ হয়েছে: খরচ"), with the phone's voice (off by default).
- **Voice from outside Lifora:** a **"Lifora voice" Quick Settings tile**, a **"Voice command" app shortcut**
  (long-press the Lifora icon), and an optional **voice bubble over other apps** (Settings → Voice; needs "Display
  over other apps"; it listens only after a tap and can be turned off from its notification).

### How to test
1. Open any mic, speak, pause for a few seconds, speak again: on most Android 13+ phones there is one start sound
   only; elsewhere the later ones should be silent. Play music and repeat: the music is never muted.
2. While it listens, tap the words: listening stops; correct a word, tap "Say more", speak: nothing is doubled.
3. Say "সাড়ে তিনশো টাকা রিকশা": the sheet shows "৩৫০ টাকা রিকশা" and the suggestion "Expense · ৳350".
4. On Home, hold the floating mic, say "কাল সকাল নয়টায় ডাক্তার", let go: the voice command sheet shows a task for
   tomorrow 9:00; Add now asks to confirm. Drag the mic to the other side; it stays there after reopening.
5. Settings → Voice: try the bubble (allow "Display over other apps"), the tile and the app shortcut; each opens
   the voice sheet over the current app.

## Voice input that listens in Bangla until you stop (version 0.22.0)

### What was built
- **Lifora's own voice sheet** on the phone's free Google speech recognizer, used by every mic (tasks, capture /
  voice widget, assistant, bazar list and trips): **Bangla by default** whatever the app's language, a
  **বাংলা ⇄ English switch inside the sheet**, the words appear while you speak and can be corrected before use.
- **Keeps listening through pauses until you tap Stop.** Google ends a sentence at every short silence; the sheet
  starts again at once and adds the new words after the earlier ones. It stops by itself after a minute with nothing
  said. "Say more" resumes; switching language restarts in the new one.
- When the phone can't listen inside apps (or doesn't know the language), a button opens Google's own voice window
  instead, in the chosen language.
- **Bazar by voice:** "আলু দুই কেজি" or "১ ডজন ডিম" fills the name, quantity and unit.
- The microphone permission is asked the first time the mic is used.

## Day brief, smarter tasks, real focus blocking, Ramadan extras and more (version 0.21.0)

### What was built
- **Home → day at a glance** (new top card): by day — next prayer, doses left or missed, tasks, money to pay or
  receive, the bazar list, today's spending and **how much more fits today** to stay inside the month's overall
  budget; from the evening — tasks, doses, prayers and habits done, and tomorrow's first thing. With a **dua of the
  day** that fits the time (adhkar in the morning and evening, before sleep at night).
- **Tasks in everyday words**: the quick box understands "কাল সকাল ১০টায় ব্যাংকে যেতে হবে" (tomorrow 10:00 with a
  reminder), "বিকেল সাড়ে ৪টায়", "প্রতি শুক্রবার বাজার" (repeats weekly), "প্রতি মাসের ১ তারিখ ভাড়া"; a
  **mic button** to say the task in Bangla or English.
- **Focus: apps are really blocked.** Turn on blocking, allow Usage access and Display over other apps once; while
  focusing, the chosen apps (Facebook, YouTube, TikTok…) are covered by a "focus time" screen with the time left
  and your task, until the session ends. No accessibility service is used.
- **Prayer**: a **home-screen widget** with the next prayer and a live countdown, today's five times and, in
  Ramadan, Sehri and Iftar; on the Prayer page in Ramadan a countdown to Iftar / end of Sehri and a **tarawih**
  tracker for the month.
- **Health**: the medicine page shows what the **guide** says about that medicine; **warnings when medicines
  taken together need care** (e.g. ciprofloxacin with calcium or iron, painkillers with blood thinners, two
  medicines of the same kind); an evening summary at about 9:30 pm of doses not answered today.
- **Bazar**: share what is still to buy on a trip; **repeat a finished bazar** as a new trip with last prices;
  bought things show **▲/▼ % against last time**, and the price box warns when something is dearer.
- **Dues**: a **polite reminder** ready to send by WhatsApp, SMS or any app on a due someone owes you.
- **Habits**: 🔊 hear the Arabic of any dua (phone's Arabic voice), a **guided morning/evening adhkar** session
  that counts and moves on by itself, and a **monthly habit report** to share.
- **Notes**: checklist templates (travel, Eid, monthly bills, weekly bazar, meeting, before the doctor);
  **draw on a photo** (the photo stays, the marked-up copy is saved as an editable sketch).
- **Links**: folders (tags) as filter chips, **course / series progress** (parts watched), and a Friday-evening
  reminder of videos waiting to be watched.
- **Documents**: a **renewal checklist** for passport, driving licence, NID, birth registration, land tax,
  insurance and warranty, with the official website.
- **Assistant**: can now answer about the family's medicines (stock, when they run out) and the bazar list.

## Medicine guide, quieter doctor report, everyday bazar picks (version 0.20.0)

### What was built
- **Health → 📘 Medicine guide** (new tab): 43 medicines common in Bangladesh (pain and fever, stomach,
  allergy and breathing, antibiotics, diabetes, heart and BP, vitamins, others) with well-known brand names, what
  each is for, how it works and what to be careful about; prescription-only ones are marked, and medicines your
  family takes show first. Search by generic or brand name or by use (e.g. "Napa", "gastric"). A **Health tips**
  part: medicine safety, dengue, fever, ORS at home, acidity, blood pressure, stroke and heart-attack signs, snake
  bite, burns, diabetes foot care and low sugar, danger signs in children, vaccines, heat, hand washing, sleep and
  mental health. Clearly marked as general information, not a prescription.
- **Doctor report** moved off the top of Health: a quiet card at the end of the Medicines and Prescriptions tabs.
- **Bazar suggestions**: everyday things (rice, atta, dal, oil, onion, eggs, fish, soap…) as one-tap chips before
  you type, in the list and in a trip (already-added things left out). Typing matches the Price Book and a built-in
  list of about 330 things, in Bangla, English or Banglish ("alu", "piyaj", "dim", "soybean"). About 90 more
  everyday things added (vegetables, fruits, fish, cleaning, stationery, bills).

## Videos that play, sketch board everywhere, Qibla and tasbih, fixes (version 0.19.0)

### What was built
- **Links: videos play in the app.** YouTube now refused embeds that don't say which app they are in (error 152/153);
  the player now identifies Lifora, plays inline, keeps the start time from the link (t=1m30s), and its full-screen
  button works (turns sideways). It pauses when you leave the app; links clicked inside open in the site's app.
  Also plays Facebook (incl. share links), Vimeo, TikTok, Instagram reels, Dailymotion, Google Drive videos and
  YouTube playlists. A note says what to do when a video is private or age-restricted.
- **Sketch board you can find**: "New sketch" next to "New note" (and in a project's Notes tab) opens the board
  straight away; a pencil in the note editor's top bar (works before the first save); a large "Sketch board"
  button on note, journal and idea pages. Saved sketches show full width and open on the board with one tap.
- **Qibla compass** on the Prayer page: the direction in degrees for your prayer place, a live compass (true north)
  that buzzes when you face the Qibla, and a calibration hint.
- **Tasbih counter** on the Prayer page: tap anywhere, rounds of 33 / 99 / 100 or free, buzz at each round,
  count and total kept.
- **Ready-made habits**: water (8 glasses), walk 30 min, Quran 10 min, sleep before 11, exercise 3 days a week,
  read 10 pages, save money, gratitude, no phone first hour, no smoking — one tap each, with sensible reminders.

### Fixed
- The lock screen is now its own top window: a picture, sheet or dialog left open no longer stays visible on top
  of it when Lifora locks.
- Files: the Camera / Gallery / File / Sketch / Scan buttons wrap to a second line instead of running off the screen
  (Sketch and Scan were hidden on most phones).
- Habits: opening and closing a count habit's counter no longer un-ticks a day you ticked by hand.
- Health: today's doses match each answer to its own time slot (answering a later dose first no longer shows
  the wrong one as taken).
- Bazar: bought things are ticked off the list instead of going to the Trash; search results for a bazar trip or
  a list item open Bazar (not Tools / Price Book).
- Bangla texts added recently now use the same polite form (আপনি / করুন) as the rest of the app.

## Popups that say what happened, smart bazar, sketch board, habits with duas, focus mode (version 0.18.0)

### What was built
- **"What just happened" popups**: saving, adding, deleting, paying, receiving, ticking a task, a prayer, a dose or a
  habit shows a short colourful card under the top bar (green for done, blue for saved, red for deleted, amber for
  warnings) that leaves by itself; swipe it up to close. Deletes have **Undo**; some have **Open**.
- **Clock that behaves**: hours and minutes are separate boxes with ▲▼, AM/PM and :00 / :15 / :30 / :45; clearing
  the minutes no longer jumps to the hour (prayer times, Jumu'ah).
- **What's coming → "All"** has a prayers on/off switch, remembered; the Home card and widget follow it.
- **Notes and journal open to read first**: the whole note with ticking checklists, tags and files; Edit below.
- **Bazar is its own section** (More → Bazar, a Home card with quick add, a home-screen widget). One smart list:
  quantity and unit, shelf, where it came from (medicine, Price Book, by hand), urgent, edit or remove; about 250
  everyday products in Bangla with their shelf and unit suggested as you type. A trip starts empty — pick what to
  take from the list. In the shop: a cart grouped by shelf in bordered boxes, pay one shop at a time (receipt #1,
  #2…), the trip stays open until "Finish bazar", and what wasn't bought goes back to the list. Guess vs real
  spend, a budget bar (left / over), trip kinds (daily, monthly, festival) and a warning when the chosen account
  can't cover a payment. Medicines are filed
  under Medicine, not Groceries. A bazar's expenses show as one stacked card per receipt in Transactions. The
  Price Book's list tab now points to Bazar.
- **Health**: today's doses for the whole family with Taken / Skip; medicines running out within a week with
  "add all to bazar"; a **doctor report** PDF (medicines with how regularly taken, tests with ranges, visits,
  vaccines, latest measurements).
- **Sketch board** (notes, journal, ideas, projects — anywhere there are files): pencil, marker, highlighter,
  eraser; line, arrow, two-way arrow, square, rounded box, circle, triangle, star, diamond, filled or not; text and
  stickers (arrows, ticks, emoji); select to move, resize, turn, recolour or delete; plain, grid, dotted or lined
  paper; pinch to zoom and pan; undo / redo. Saved as a picture that keeps the drawing inside, so "Edit sketch"
  opens it again.
- **Habits**: yes / no, count (tap anywhere, a buzz each time) or timer; every day, chosen days or X times a week;
  several reminders; groups; skip a day without breaking the streak; a note for the day; streak and best that
  understand rest days; a year heat-map and the last 8 weeks; a "today" ring.
- **Dua & zikr library** (Habits → 📖): Sayyidul Istighfar, tasbih after salah, Ayatul Kursi, the three Quls,
  "Bismillahilladhi la yadurru", "Hasbiyallahu", SubhanAllahi wa bihamdihi, tahlil, istighfar, salawat, duas for
  sleeping and waking, eating, leaving home, the toilet, sneezing, the mosque and travelling — each with Arabic,
  Bangla pronunciation, meaning, virtue and the hadith or Quran reference. One tap makes it a counting habit that
  shows the Arabic of the part being said. A note asks to check with a trusted scholar.
- **Focus**: a task or your own words; 25 / 50 / 90 minutes or your own; Pomodoro rounds with breaks; a full-screen
  timer ring with pause and stop (asked first); a summary with "mark task done"; history with today, the last
  7 days and a chart. Optional screen pinning to Lifora and Do Not Disturb (put back afterwards). A list of apps to
  block is kept (social apps chosen); blocking them arrives with an accessibility service in a later update.

## Everything on one timeline, pages before editors, shared accounts, bazar (version 0.17.0)

### What was built
- **What's coming** (More → What's coming, a Home card and a home-screen widget): tasks and call reminders, medicine
  doses, prayers and jamaats, money owed both ways, bills, goals and projects, vaccines and doctor visits,
  appointments, document expiry and warranties, habits, rent, exams, festivals and shopping trips on one line.
  Coming / Done / Missed; 6 h, 12 h, today, 3, 7, 30 days or any dates; filters (tasks, health, prayer, money,
  goals); money in and out for the period; quick "Done", "Taken", "Prayed" on each row; tap opens the item.
- **A page first, then Edit**: tasks, medicines, prescriptions, tests, vaccines, documents and valuables open a
  page to read (status, history, files); the pencil opens the editor.
- **Medicine page**: dose (1+0+½), food, reminders, course day "6 of 14", doses taken / skipped / missed and how
  regular (%), a 4-week calendar, stock left after "Taken" and what should be left by the plan, the day it runs
  out, "buy N more to finish", one tap to the shopping list, the prescription it came from, "stop this medicine".
  Today's doses can be answered on the page. Each answer is kept with its time and slot.
- **Health split**: each tab has its own form: prescription (patient, doctor from People, symptoms, diagnosis,
  medicines and tests given, next visit, photo), medicine, test or report (result, unit, normal range, lab, earlier
  results), vaccine (dose number, place). A prescription's medicines and tests become their own records, linked.
  Older records are read as before. Inbox "medicine" makes a medicine of its own.
- **Family members**: a compact row of round avatars with the number of medicines; "All" opens a searchable list,
  so 15 members stay tidy; a one-line summary of the chosen member.
- **Shared accounts**: an account (cash, bKash, Nagad, bank) is kept once and used by every business. Accounts are
  grouped by kind with "used by" businesses; the account page shows whose money is in it (per business) and filters
  its entries by business; a business page shows its money in each account. "Usually used for" can be left as
  common / personal cash. The transaction form lists all accounts (the business's usual ones first).
- **Dues like a ledger**: Timeline (overdue, this week, later, no date, settled) or By person (net, open dues,
  since when), with search, filters (they owe / I owe / overdue / business / role) and sort; "Dues" on a person
  shows only theirs. People: search, "with dues", sort by name or balance, count.
- **Bills**: "Later" puts a bill off (1, 3, 7, 15 days or month end) and each bill shows its history (paid,
  postponed, skipped).
- **Bazar** (Tools → Shopping): a trip in three steps — list (from the shopping list, with medicines running low,
  rough prices from the Price Book), at the shop (tick with the real price, or several things for one price),
  pay (one or more accounts; the rest on the shop's credit). Finishing records one expense per payment and
  category with each thing as a line, a due to the shop for the credit, prices in the Price Book, medicine stock
  topped up, and clears the shopping list. Budget, shop and business per trip; this month's shopping total.
- **Prayer**: several mosques with their own jamaat times, switched by place; Jumu'ah and khutbah times; "time to
  leave" before each jamaat from the walk to the mosque; Sehri and Iftar reminders in Ramadan; today's makruh
  times; this month's ticked prayers and qaza left from the last 30 days with "made up one".
- **Exact place name**: the road, area and city (several geocoder results; OpenStreetMap over HTTPS with only the
  coordinates when the phone only knows the district — can be turned off); the full address under it; "Name this
  place" (Home, Office) is used whenever you are there.
- **Amounts can be sums**: type 500+250×2 in any amount field; the result shows as you type and is saved.
- Person roles Doctor and Shop.

### How to test
1. Home → What's coming card: switch 6 h / today / 3 days; tap "Taken" on a medicine dose; "See all" → Missed.
2. Tasks → tap a task: the page opens; ✎ edits. Health → Medicines → New medicine; open it: course, history, stock.
3. Health → Prescriptions → New prescription with two medicines: both appear under Medicines, linked back.
4. Finance → Accounts: accounts by kind; open bKash: "Whose money is in it" and the business filter.
5. Finance → Dues → By person; search a name; "Dues" shows only theirs.
6. Tools → Shopping → New → tick things with prices → pay part from bKash, part cash, rest on credit → Finish:
   Transactions shows one expense per payment and category; Dues shows the shop.
7. Prayer: add a mosque here with a walk time; set Jumu'ah; turn on "Leave in time".

## Crash fix (version 0.16.1)

### Fixed
- Prayer: tapping an azan or jamaat time set as "+30" or "+45" minutes crashed the app (it was read as hour 30).
  The fixed-time picker now starts at the time that setting gives today.
- Lists that could show the same entry twice (two medicines with one name in a prescription, the same class added
  twice, two meter readings at one moment) could crash; every row now has its own key.

## Alarms with sound, prayer times, dues, links, health, tools and more (version 0.16.0)

### What was built
- **Alarms**: every reminder can ring as a full alarm (looping sound, vibration, a popup over other apps), ring as a
  normal sound, or stay silent: per task and medicine, with defaults per kind in Settings → Notifications. Pick the
  sound per kind (tasks, medicine, calls, azan, jamaat) from the phone's tones or your own file; ring length; test alarm.
- **Prayer**: azan and jamaat time for each prayer (minutes after the start, or the mosque's fixed time) in one compact
  table; separate reminders at the start, at azan and before jamaat, each off / silent / sound / alarm.
- **Call reminders**: pick a contact (no contacts permission) and a time; it rings as an alarm with "Call now".
- **Dues**: loans and paybacks no longer fill the transaction list (a chip shows them); a due can list goods taken
  (item × qty @ price); the tab is now "Dues".
- **Links**: nothing is guessed any more; edit the title and description; watch YouTube / Facebook / Vimeo in the app;
  "AI summary" reads the page and writes one or two lines; watch-later list with the video's length, a "tonight 9 PM"
  reminder and a watched tick.
- **Ideas**: "Write a new idea" opens the full idea editor straight away.
- **Health**: a card per family member; tabs for medicines, prescriptions (with photos), tests & reports, vaccines.
- **Price Book**: price timeline with ▲/▼ against the previous price; "Add a price" suggests saved products as you type.
- **Voice**: বাং / EN switch on the microphone, mic in task, note and idea editors, and a 1×1 voice widget.
- **Tools** (new section): festival budget, rent & tenants, bike/car log, student mode, sleep & water, lent items, food
  calories from a photo.
- **Sales**: paste a WhatsApp order to fill a sale draft.
- **Report card**: AI month summary in Bangla. **Weekly review** on Friday evening, saved to the journal.
- **Vault**: expiry calendar of documents and warranties. **Notes**: lock a secret note with fingerprint.
- **Family books**: shared shopping list, end-to-end encrypted.
- **Import bank statement** (CSV or PDF) without duplicates.
- **Appearance**: main color and compact cards.
- **Translation**: receipts "Show in Bangla" and note translation on the phone; text from a photo (Bangla and
  handwriting through the photo AI).
- **Web page for your computer**: a one-file snapshot of balances, dues and transactions with search.
- **Quiet during jamaat**: alarms that fall from 5 minutes before a jamaat to 15 minutes after ring right after it.
- **Prayer location from GPS**: a fresh fix with the area's name, kept up to date as you travel.
- **Medicine**: dose buttons (morning / noon / night, ½ steps, form, before/after food, days); reminders say how much;
  stock at home counts down on "Taken" and warns at 3 days, adding it to the shopping list.
- **Balances explained**: "Where this balance comes from" on each account; loan rows marked 🤝 Dues; the month's
  hidden loan moves shown on the Transactions tab.
- **Tasks**: call reminder, priorities, focus and projects as named chips; Tasks also in More.
- **Shop credit book**, **Quran & hadith tracker**, **doctor appointments**, **electricity meters** (several);
  "shopping → one expense" reserved for later.
- **Day summary before sleep**, **today on the lock screen**, and Drive backup that runs the same day new files arrive.

## Links fixes (version 0.15.1)

### Fixed
- The Links section had no way in: it is now in More (next to Inbox), and "View Links" appears after a link is saved
  (capture sheet, floating sheet, clipboard sheet).
- Text shared into the app itself went to the Inbox even when it was just a link: it now goes to Links.
- Search showed a link as "Collection item" and opened it in the note editor: it now shows as a link and opens Links.
- "Add the sure ones" (Inbox and the evening summary) could file a link as a note: links are left for Links.

### What was built
- Links already in the Inbox: "Move to Links" on each such item (card and details), and "Move all" when several are there.

## Links, family split, prayer log, focus, money tools and more (version 0.15.0)

### What was built
- **Links**: copying, sharing or typing just a link (WhatsApp, YouTube, Facebook, any site) saves it in the new Links
  section instead of the Inbox, with the page's title and description (YouTube via oEmbed); when the page says nothing
  useful and an AI is set up, the AI writes a short line (marked "by AI"). Search, videos / websites, open, copy, share.
- **Family books**: who shares an expense and different amounts per person.
- **Bill calendar**: every bill, income and loan date of the month.
- **Prayer log**: tick prayers (also "Prayed" on the notification), streak of complete days; "Taken" on medicine
  reminders is logged; both show in the Timeline.
- **Priorities** (urgent / important, today's top three) and **Focus** timer (notifications silent meanwhile).
- **Price Book**: price change alerts (±10%), "Buy again" suggestions, list ordered by the cheapest shop.
- **Scan** documents into a PDF from any record; a document's expiry date is read from the scan.
- **Emergency card** (Health), optionally readable on the lock screen.
- **Legacy note** (Finance): overview of accounts, dues, assets and documents plus instructions; PDF after a warning.
- **Cash memo** PDF for sales.
- **Money tools**: Bangladesh tax estimate (2024-25 rules), save-first share of income, subscriptions with yearly cost.
- **Home**: hide or show cards; **Report card** for a month or a whole year.
- **Vaccines** with next-dose reminders on health profiles.

## Ideas, insisting reminders, choose where it goes, timeline and family books (version 0.14.0)

### Fixed
- Loans: "আঃ হাকিম কে ১২০ টাকা ধার দিয়েছি" did not find the person (space before কে, titles like আঃ / মোঃ,
  two-word names); the due editor now also creates a new person on save. Matching people tolerates spellings.
- Ideas could not be opened, copied or edited; long ideas filled the list.

### What was built
- **Loans & dues**: clearer names (lent / borrowed) and a balance per person.
- **Ideas**: two-line previews; a full view to select, copy, share, edit, move to a project, make a task or note;
  photos, files and **finger drawings** (on any record).
- **Important reminders**: tasks marked "Keep reminding" and medicines repeat every few minutes until Done / Taken or
  a later time (5 / 10 / 20 / 30 min or any number); then "missed". A reminder card on the lock screen and, if allowed,
  over other apps. Prayer times are not repeated.
- **Where to?**: on every capture and Inbox item — Inbox, a kind, straight into a project (as idea, task or note), the
  medicine list or the price book; Lifora learns the habit ("Idea → LifOra").
- **Timeline** of any day with a month heatmap; **cash forecast** for 30 days; **goal pace**; **receipts** on
  transactions with warranty reminders; **zakat year, sadaqah goal and Ramadan** countdown and reminders.
- **Voice diary** (one sentence → several entries), **health trends** with a PDF for the doctor, **Today widget**
  with spend-left-today and a ✓ for the next task, **month report card** as a picture.
- **Family books**: shared expenses, end-to-end encrypted, joined by QR; balances and settle-up.

## Notifications, smarter Inbox and insights (version 0.13.0)

### Fixed (alarms and notifications audit)
- On Android 13+ the notification permission was only asked on the Dues screen, so reminders could be silently dropped:
  it is now asked once after start, and Settings → Notifications shows it with an Allow button.
- Reminders used inexact alarms that phones may delay: they now use exact alarms when allowed (prayer, medicine, tasks).
- Android removes alarms when an app is updated: they are now planned again after an update and when the exact-alarm
  permission changes.
- Budget alerts were marked as sent even when they could not be shown: now only when really shown.
- All notifications used one channel and a generic icon: each kind has its own channel and the Lifora leaf icon.
- Loan words ("ধার দিলাম") were outvoted by older learning and filed as expenses.

### What was built
- **Settings → Notifications**: phone status (permission, exact alarms, battery, Do Not Disturb), one master switch,
  quiet hours (prayer and medicine may still ring), a switch for each kind, briefing and evening-summary times, test.
- **Reminder actions**: Done on tasks and habits, Snooze 10 minutes.
- **Evening Inbox summary** with "Add the sure ones".
- **Copied text**: opening the floating sheet empty puts in text copied in the last 5 minutes (with Remove);
  **Lifora Inbox** appears in Android's share sheet, also from the copy preview.
- **Loans in the Inbox**: "রহিমকে ৫০০০ টাকা ধার দিলাম" becomes a due with the person; without a name it opens the due
  editor filled in.
- **Commands and hints**: /খ, /আ, /কাজ, /নোট, /ধার …; while typing, hints for categories, people and commands.
- **Rules**: Lifora suggests a rule after the same thing is filed the same way a few times; rules can add without asking,
  with Undo in the Inbox; a Rules list to add, switch and delete.
- **Batch import**: several pasted money messages become one item each; a message whose transaction ID is already in
  Lifora is skipped; up to 10 photos at once.
- **Insights on Home** (on the phone, no AI): bills paid every month (one tap to make a bill), unusual spending,
  budget pace, last month's story; also an Insights notification.
- **Assistant** can offer an entry as a card; it is saved only after you tap Add.
- **Search by meaning**: ডাক্তার also finds hospital and ওষুধ; small spelling slips are forgiven.
- **AI cost control**: suggested model order from the last 30 days, alerts at 80% and 100% of a monthly limit, and how
  many Inbox items were sorted on the phone without AI.

## Capture everywhere (version 0.12.0)

### What was built
- **Quick Capture result**: after saving, the sheet shows an animated tick, "Saved to Inbox" and what Lifora suggests,
  with Add now (confirmed), View Inbox and Write more; a short buzz confirms; it closes by itself after a few seconds.
  While typing, a live suggestion line shows what it will become.
- **Copied text**: when you copy text in another app and open Lifora, a banner asks "Copied text found — add it to the
  Inbox?" The text is read only after "Add" (Android may then show its own "pasted" notice); then it can be kept in the
  Inbox or added now. Asked once per copy; passwords / codes marked sensitive and text copied inside Lifora are never
  offered. Can be switched off in Settings.
- **Floating capture over other apps**: "Lifora" in the text selection menu (Copy / Select all…), Share → Lifora, the new
  Quick Settings tile "Lifora capture" and the widget's note button open a sheet over the current app: edit the text,
  see the suggestion, Save to Inbox or Add now, and you stay where you were. When Lifora is locked, only Save to Inbox.
- **Inbox**: a newly captured item glows for a few seconds; the Inbox icon on Home bounces when something arrives.

## Inbox details and AI history (version 0.11.0)

### Fixed
- Opening an Inbox item in the editor and going back without saving no longer removes it: the item leaves the Inbox
  only when the task, note or transaction is actually saved (and the brain learns only then).

### What was built
- **Inbox list** shows a short hint with the suggested actions; tapping an item opens its full details (whole text,
  suggestion with amount / date / category / account and why, other choices, all actions).
- **Confirmation** before every action that changes data: add, add all sure ones, move to Trash.
- **AI tests** run inline on each model with an animated progress and a clear result (time and tokens, or the reason).
- **AI history** (Settings → AI → history): every AI request with time, job, connection, model, tokens, duration,
  success or error, and whether it was a fallback; filters by job, connection and errors; today and month totals.
- **Connection details**: tap a connection for its status (active / not in use / no key), what it is used for, last
  use, this month and all-time requests, success rate, tokens and cost, use by job and by model (with tests), and its
  recent requests.
- The history is stored only on this phone (not synced to Supabase): keys and connections are per phone, it would
  only use cloud space, and it is kept in Drive backups.

## Smart Inbox, AI connections and UI standards (version 0.10.0)

### What was built
- **Smart Inbox**: every captured note comes with a proposal worked out on the phone, without AI: task (with date and
  time), note, idea, expense or income (amount, category, account). Icon actions: ✓ add, ✎ edit with everything filled
  in, ✨ arrange with AI, ⋮ more. Other suggestions as chips; "Not sure" when unsure; "Add all sure ones" in the top bar.
- **Learns on the phone**: built-in Bangla / English / Banglish examples plus your own tasks, notes and transactions;
  every accept and correction teaches it. Kept encrypted on the phone and in Drive backups; never synced or sent.
- **Photos to the Inbox**: text read on the phone; Bangla or unclear photos read by the AI when one is set up.
- **AI connections**: several keys and services side by side (Claude, OpenAI-compatible, OpenRouter, Gemini), third-party
  base URLs, model lists read from each service, per-task order (Inbox, photos, Assistant) with automatic failover,
  monthly limits, usage per connection, low effort for simple jobs.
- **UI standards** (`docs/UI_GUIDELINES.md`): every icon action is named and shows its name on long press; short
  standard button labels; ⓘ info only for hard or risky settings; a test keeps it that way.

### Not yet
- The photo itself is not kept for Inbox photos (its text is); receipts keep their photo as before.
- Choosing per connection which data may be sent; Google sign-in still needs the Google Cloud setup.

## 1E part 2: Google sign-in and Google Drive backup (version 0.9.0)

### What was built
- **Continue with Google** in Settings → Account & sync (Google account picker → your Supabase account, same sync as e-mail).
- **Google Drive backup**: everything on the phone (database, photos and files, settings, the keys to open them) in one
  file locked with a backup password (AES-256-GCM, PBKDF2 600,000 rounds), stored in Drive's hidden app folder that only
  Lifora can read. Back up now, weekly automatic backup on Wi-Fi, newest 3 kept.
- **Restore from Google Drive** on any phone: checks the password, then replaces the app data at the next start and restarts.
- GitHub Actions: the APK gets the Google client ID from the `GOOGLE_WEB_CLIENT_ID` secret; a new workflow turns on
  Google sign-in in Supabase from `GOOGLE_WEB_CLIENT_ID` / `GOOGLE_WEB_CLIENT_SECRET`.

### Needs you once
- The Google Cloud steps in `docs/SETUP.md` (project, Drive API, consent screen with you as test user, Android and Web
  clients) and the two GitHub secrets. Until then the Google button is hidden and Drive says "not set up".

## 1I, 2B, 2C, 2D, 3B, 3C, 3D (version 0.8.0)

### Fixed
- **Autofill crash** on some phones (seen on vivo, Android 16): reading another app's login screen could crash when a field had
  no value or hint. Every value from other apps is now treated as possibly missing, and any problem means "no suggestions"
  instead of a crash.

### What was built
- **Import passwords** (Secrets → settings → Import passwords): Google Password Manager / Chrome, Bitwarden and other CSV files.
  Duplicates are skipped, changed passwords updated, and the app offers to delete the CSV file afterwards.
- **Voice input** (Bangla / English) in Quick Capture and the Assistant.
- **Sort with AI** in the Inbox: the AI proposes what each item is (task, note, expense...); nothing is saved until you accept.
- **Daily briefing** (7:00) and **weekly review** (Friday 20:00) notifications; switch off in Settings.
- **Receipt scan**: photo → shop, date, items and total (AI vision when set up, on-phone text reading otherwise) → one
  transaction plus Price Book entries. Text in image attachments becomes searchable. Share a photo or text from any app to Lifora.
- **Prayer times** for 64 districts (method, madhab, Hijri date, sehri / iftar), prayer reminders and silent / vibrate / DND
  around each prayer that turns itself back.
- **bKash / Nagad / Rocket / bank notifications** become Inbox items with "Add as transaction" (off by default; never saved silently).
- **Zakat calculator** filled from your accounts, dues and gold / silver assets (silver or gold nisab, 2.5%).
- **Assets & warranty**: value counted in net worth, receipt and warranty card attached, reminder before the warranty ends.
- **Home-screen widgets**: Quick add (expense, income, note, receipt) and Today (spent today, tasks due, next prayer, Hijri date).
- **PDF report** and **Excel (.xlsx)** export from Reports; "Export everything (Excel)" in Accounts.

### Not yet
- Google sign-in / Google Drive (needs a Google Cloud project, see `docs/SETUP.md`), shared spaces (3E), semantic search,
  voice notes with audio, phone modes for meetings and places.
- On-phone receipt reading understands English letters only; Bangla receipts need an AI key (Settings → AI).

## 1E: Cloud account and sync (version 0.7.0)

### What was built
- **Account & sync** (Settings → Account & sync): create an account or sign in with e-mail and password; password reset.
  The session is stored encrypted on the phone. Sign out keeps your data on the phone.
- **Sync** to your own Supabase project: every hour, when the app opens or closes, and with "Sync now".
  Works offline; changes wait and are sent later. Status shows the last sync, waiting changes and any problem.
  - Every change is caught (also permanent deletes from Trash) and the newer edit wins when two phones changed the same item.
  - The first sign-in on a phone uploads what is already there and downloads everything from the cloud.
- **Secrets, end to end**: vault items leave the phone already encrypted; the cloud stores only the vault key wrapped by your
  master password and recovery code. A new phone gets the vault after sign-in and opens it with the same master password.
  Two different vaults are never mixed (the app explains how to move one over with the backup file).
- **Server**: one sync table with row level security (each user sees only their own rows) and a "newer wins" upload
  function, applied automatically by GitHub Actions from `supabase/migrations`; a keep-alive job stops the free project
  from pausing.
- **Export all data (JSON)** in Account & sync.
- Setup notes in `docs/SETUP.md`.

### Not yet
- Google sign-in and Google Drive (attachment files and encrypted Drive backup) need a Google Cloud project; next step.
- AI chats, the search index and the vault activity log stay on each phone.

### How to test
1. Settings → Account & sync → e-mail + password → Create account → open the confirmation e-mail → Sign in.
2. Add a transaction; tap Sync now; "waiting" becomes 0.
3. On a second phone (or after reinstalling), sign in with the same account: your data appears. Secrets open with the same
   master password.

## 1G + 1H + 2A + 3A: Finance polish, autofill, Assistant, calendar and habits (version 0.6.0)

### 1G: Finance polish
- **Edit a due payment** (tap it): amount, date, account and note; its transaction follows.
- **Transaction filters**: type, account, category (with its sub-categories), person, minimum / maximum amount.
- **Recurring bills and income** (Finance → Accounts → Recurring bills): rent, salary, internet, school fees…
  "Mark paid" records the transaction (change the amount if it differed) and moves to the next date; "Skip" for a month
  without it; reminders some days before; "Record automatically" for fixed salary or rent; pause or end date.
- **Budgets** (Finance → Accounts → Budgets): a monthly limit per category and/or business, with a warning at the level
  you choose (once a month).
- **Reports**: comparison with the previous period (▲▼ %), cash flow per account, this month's budgets.
- **Exchange rate history**: earlier rates are listed under each currency.

### 1H: Autofill and vault backup
- **Lifora fills passwords in other apps and websites** (Secrets → settings → Autofill → turn on in phone settings).
  Matching logins are suggested; the vault always asks for fingerprint or master password first; new logins can be
  saved with one tap; every fill is in the vault activity log. Lifora never fills into itself.
- **Encrypted vault backup**: save the whole vault as one encrypted file and import it on another phone (newer versions
  win). It opens only with the master password; cloud sync (1E) will use the same end-to-end format.

### 2A: Assistant
- Ask about your money, dues, tasks and notes in Bangla or English (More → Assistant).
- Bring your own key: **Claude** (default model claude-opus-5-5; Sonnet and Haiku available), **OpenAI**, **Gemini** or
  **OpenRouter**. Keys are encrypted on the phone. Token usage this month (and a cost estimate for Claude) is shown.
- The Assistant reads your data through tools on the phone (search, finance overview, transactions, dues, tasks, item
  details) and cites what it used — tap a citation to open the item. It can only read. Secrets, document numbers and
  files are never sent.
- Copy an answer or save it as a note; chat history; suggested questions.

### 3A: Calendar, reminders, habits, goals
- **Calendar** (More → Calendar): tasks, project start/finish, dues, recurring bills, document expiries, goal deadlines
  and journal entries on one month view (week starts on Saturday). Add a task on any day.
- **Timed reminders**: tasks with a time, **medicine times** (Health → medicine → Remind me, e.g. 08:00, 20:00, until a
  date) and habits ring at the exact time, also after a restart.
- **Habits** (More → Habits): tick each day, streak, best streak, 4-week score, an 18-week heat-map (tap a day to fix it),
  days per week and a reminder time.
- **Goals** (More → Goals): money goals linked to an account fill up by themselves; others you update; deadlines appear
  on the calendar.

### How to test
1. Finance → Accounts → Recurring bills → New: "House rent", 8000, monthly → Mark paid → a transaction appears.
2. Finance → Accounts → Budgets → New: Food 5000 → Reports shows the bar.
3. Secrets → settings (gear) → Autofill → turn on → open any app's login screen → tap "Lifora" above the keyboard.
4. More → Assistant → Add an API key (Claude key from platform.claude.com) → ask "এই মাসে কত খরচ হলো?".
5. Health → a record → medicine → Remind me → 1–2 minutes from now → wait for the notification.
6. More → Habits → New habit → tick it; More → Calendar.

## Finance & People V2 (version 0.5.0)

### What was built
**Business first, then its accounts**
- In the transaction form the business is chosen first; the account list shows only that business's accounts
  (plus accounts not tied to any business). So two "bKash" accounts of two businesses never get mixed up.
- "Other account…" lets you pay a business cost from personal money (or receive business income into a personal
  account). It still counts as that business's expense / income, and the form says so.
- Opening the form from an account or business page fills both in.

**Move money (replaces Transfer / Business transfer)**
- Choose From (business + account) and To (business + account). Lifora decides what it is and explains it:
  - same business → transfer: cash, profit and capital unchanged;
  - business → Personal → owner draw: the business's capital goes down, never an expense or income;
  - Personal → business → owner investment: capital goes up, never income;
  - business → business → capital moves from one to the other.

**Account page** (tap an account): balance, opening balance (locked), money in / out this month, transactions with
the balance after each one, and Expense / Income / Move money / **Adjust balance**. Editing is behind the pencil.
- Once an account has transactions, its opening balance can no longer be edited. Corrections are made with
  **Adjust balance**: type the real balance and the difference is saved as a visible correction (not income/expense).

**Business page** (tap a business): profit / income / expense for this month, this year or all time, cash in its
accounts, to receive / to pay, owner money in / out, sales and purchases with estimated margin, top customers,
top items, its accounts (add one here), and its transactions. Actions: New sale, New purchase, Income, Expense,
Move money, Items.

**Sales and purchases (light CRM)**
- Items with sale price and cost price per business (remembered automatically from sales / purchases; no stock).
- Sale / purchase form: customer or supplier, item lines (quantity, unit, price, cost), discount, total, paid now.
  The unpaid part becomes a due for that person automatically ("Rahim owes ৳2,000 for Rui fish"),
  so profit counts the whole sale while the account only shows what was really received.
- Deleting a sale also takes its credit due to Trash (and Restore brings both back).

**People V2**
- Roles (customer, supplier, family, friend, staff, other) with a filter, second phone, address.
- Call / WhatsApp / SMS buttons; New sale, New purchase, Add due and **Statement** on the person page.
- Statement of who owes whom and why, with the running balance: share as WhatsApp / text, an image, or a PDF.
- Sales and purchases with that person are listed on their page.

**Also**
- Accounts tab grouped by business with totals; tap the business for its page.
- Export all transactions as CSV (Accounts tab → Export), opens in Excel / Google Sheets with Bangla intact.

### How to test
1. Finance → Accounts → Business units → New business "Fish" → tap Fish → Add account "bKash Fish".
2. On the Fish page: New sale → Add item → "Rui fish", 20, price 250, cost 180 → Received now 3000 → Customer "Rahim"
   → Save. The Fish page shows ৳5,000 income, ৳2,000 to receive and the margin; bKash Fish shows ৳3,000.
3. Rahim's page → Statement → WhatsApp / Image / PDF.
4. Fish page → Move money → To: Personal / Cash in hand → read the explanation; profit stays the same.
5. Open bKash Fish → Adjust balance → type a different amount → a correction appears; Edit shows the opening balance locked.

## Milestones 1C + 1D: Connections, Price Book, Search and Life sections (version 0.4.0)

### What was built
**Tasks (bottom bar → কাজ / Tasks)**
- Quick add for today, full editor: due date and time, priority, repeat (daily / weekly / monthly / yearly),
  sub-tasks (checklist), project, notes, tags, files and links.
- Filters: Today, Upcoming, Overdue, All, Done. Finishing a repeating task creates the next one automatically.
- Home's "Today" card now lists tasks due today and overdue; tick them off from Home.

**Projects (More → Projects)**
- Stage (Idea → Planning → In progress → On hold → Done), business, goal, budget, start / finish dates.
- Project page tabs: Tasks, Board (Kanban by status), Ideas (turn an idea into a task in one tap), Notes,
  Timeline, Files. Budget vs. money actually spent (expenses linked to the project).
- Quick ideas without a project.

**Notes & Journal (More → Notes & Journal)**
- Notes with Markdown (bold, italic, lists, checklists you can tick in preview), folders, colours, pin, tags.
- Journal with mood and "On this day" (entries from the same date in earlier years).
- Activity log: one-line "what I just did" entries with time.

**Health (More → Health)**
- Profiles for you and anyone in People. Records with medicines (dose, schedule), tests and results, doctor,
  notes and files. Add a cost and it becomes a linked expense. A clear "not medical advice" note.

**Document vault (More → Vault)**
- Passports, NID, certificates, licences… with number, issue and expiry dates, and expiry reminders
  (you choose how many days before). Files attached here are **encrypted** on the phone.
  Opening the vault asks for fingerprint / screen lock.

**Custom collections (More → Collections)**
- Make your own sections (for example "Fish shipments"): build fields (text, number, money, date, yes/no,
  choice, person, link), choose a list, card or table view. Turn any item into a transaction.

**Price Book (More → Price Book)**
- Products (brand, variant, size, unit, barcode) with duplicate suggestions; shops and online pages with area / city.
- Add a price or a purchase: unit price is worked out for you (৳/kg, ৳/L, ৳/piece…), and you are warned if
  you paid less before. "I bought it" records the expense in the chosen account at the same time.
- Product page: lowest / average / highest, price history chart, latest price at each shop, city and
  online-vs-offline comparison, every entry.
- Shopping list with last price and cheapest shop.

**Connections everywhere**
- **Files**: camera, gallery or any file on every task, project, note, health record, document and collection item.
- **Links**: link anything to anything (a task to a transaction, a note to a person…) and open it from either side.
- **Tags** and **version history** (the last 20 versions of each item can be restored).

**Search (Home → search icon)**
- One search across tasks, notes, projects, health, documents, products, transactions, dues, people and the Inbox.
  Works in Bangla and English, with Bangla or Latin digits; filter by type.

**Inbox**
- "File it as…" turns a captured item into a task, note, idea or an expense.

### Changes from the plan
- Search uses a simple word index instead of SQLite full-text search, because full-text search splits Bangla words badly.
- Files are kept on the phone for now; Google Drive upload arrives with 1E (cloud).
- The full People and Finance redesign is planned separately (see docs/FINANCE_PEOPLE_V2_PLAN.md).

### How to test
1. Tasks tab: type a task in the quick box and press +. Tap "New task", set a date and repeat "Daily", save, tick it:
   a new copy appears for tomorrow.
2. More → Projects → New project, then add tasks and ideas on its page, and look at the Board tab.
3. More → Price Book → New product "Milk", add two prices at two shops (one with "I bought it" on).
   Open the product page to see the comparison; check Finance for the expense.
4. More → Vault: add a document with an expiry date next week and a photo.
5. Home → search: type "milk" or a person's name.

## Milestone 1B: Money core + Secrets vault (version 0.3.0)

### What was built
**Finance (bottom bar → হিসাব / Finance)**
- **Business units** (Personal is created for you; add Fish, Chador, Shop…), each with colour and icon; archive instead of delete.
- **Accounts & wallets**: cash, bKash, Nagad, Rocket, bank, card, other; opening balance, currency, default business.
  A "Cash in hand" account is created for you.
- **Categories**: ready-made Bangla/English tree (Food → Groceries, Transport → Rickshaw/CNG/Bus, Utilities → Electricity…,
  Business → Stock purchase…, and income: Sales, Commission, Rent, Salary…). Rename, add, nest, recolour, archive.
  Income "sources" are income categories.
- **Transactions**: expense, income, transfer between accounts (different currencies supported), and business-to-business
  transfer (owner draw / investment). Each keeps business, account, category, person, date and note.
  The form remembers what you used last for each type.
- **Month view** with income / expense / net, business filter and search.
- **Dues (Ledger)**: they owe me / I owe them, by person and business, with given date, due date, reason.
  "Money moved now" records the lending/borrowing in an account; switch it off for credit sales or old dues.
  **Partial payments** each create the matching repayment transaction. Remaining amount, progress bar, overdue badge,
  per-business totals. Loans and repayments change balances but are never counted as income or expense.
- **Due reminders**: a daily notification (about 9 AM) for dues due today/tomorrow and overdue ones.
- **Reports**: this month / last month / this year / last 12 months, per business; income, expense, profit/loss;
  6-month income-vs-expense chart; profit by business; spending by category (donut); net-worth breakdown.
- **Total cash and net worth** (cash + receivables − payables) on Finance and Home. Foreign currencies are converted
  with **exchange rates you enter** (Accounts → Exchange rates).
- **People**: list with what each person owes / is owed, person page with dues by business and transactions.
- **Home** now shows real numbers: total cash with this month's income/expense, quick Expense / Income / Due buttons,
  today's spending and overdue count, upcoming dues, net worth, recent transactions.
- Trash now also holds transactions, dues (with their payments) and people.

**Secrets vault (All sections → সিক্রেটস / Secrets)**
- Separate **master password** (never stored), **recovery code** shown once, optional **fingerprint/face** unlock
  (strong biometrics only), auto-lock (on leaving / 1 / 5 / 15 min) and locking together with the app lock.
- Everything is **encrypted on the phone** (AES-256-GCM; key from your password with PBKDF2, 600,000 rounds).
  Even titles are encrypted; nothing readable is stored.
- **15 templates** (login, email, GitHub, database, API key, server/SSH, domain & hosting, app signing key,
  app/project, bank card, mobile banking, Wi-Fi, secure note, recovery codes, custom), every one extendable with
  your own fields of 12 types; save your own layouts as templates.
- **Apps & projects map**: link an app to its GitHub account, database, API keys…; each item shows "Linked items"
  and "Used by".
- **2FA codes** (TOTP) shown live, **password generator** with strength meter, copy with automatic clipboard clearing
  after 30 s, show/hide, favourites, groups, search (never searches secret values), activity log, change password,
  new recovery code, delete vault.

**Design**
- Every form pop-up is now a bottom sheet; pickers close with an animation and hide the keyboard first.

### How to test on your phone
1. **Finance → Accounts**: open "Cash in hand", set an opening balance. Add a bKash account. Open *Business units* and
   add "মাছের ব্যবসা".
2. **Finance → + Add transaction**: an expense of 850 for Groceries from bKash (Personal). An income of 2,000 (Sales)
   for the fish business. A *Business transfer* of 500 from the fish business to Personal.
3. **Dues → + Add due**: Rahim, 5,000, "আমি পাবো", due date in two days, money moved from cash. Open it,
   *Add payment* 2,000. Check the remaining 3,000, the cash balance and that Reports do not count it as expense.
4. **Reports**: switch periods and businesses.
5. **More → মানুষ**: open Rahim.
6. **More → সিক্রেটস**: create the vault, **write the recovery code on paper**, add a GitHub account and an
   App/project, link them, lock and unlock, try fingerprint in *Vault settings*.

### Setup you must do
- None. On Android 13+, allow notifications when asked (for due reminders).

### Known limits / next
- Budgets, PDF/Excel export, recurring bills, notification capture and zakat are Phase 3 as planned.
- Secrets: sync to other devices (1E), autofill in other apps and encrypted file attachments come later
  (waiting for your answers on sync and autofill).

## Redesign: "Frosted Pastel" (version 0.2.0)

You picked design 02 from ten mockups. Every 1A screen was rebuilt in that style; features are unchanged.

### What changed
- **Look:** soft pastel background with slowly drifting colour clouds; frosted-glass cards with a bright edge,
  glossy sheen and soft coloured shadow; indigo → violet → pink gradients; bold large type for amounts.
- **Matching dark mode** (glass on deep navy with violet glow).
- **Each section has its own gradient icon** (Finance green-teal, Ledger amber, Health pink, Vault purple, …).
- **Motion:** cards fade and rise in one after another; buttons press in and spring back with a light vibration;
  numbers count up; the hero chart draws itself; screens slide and fade between each other; the floating
  glass bottom bar bounces the selected icon; empty-state icons float gently; a wrong PIN shakes the dots.
- **Home:** gradient "Total cash" card with chart first (like the mockup), quick buttons
  (Expense, Income, Due, Note), glass Inbox card, dues card with To receive / To pay boxes.
  "Arrange cards" moved to the bottom of Home.
- **New setting:** Settings → General → *Reduce motion* turns off moving backgrounds and animations.
- New app icon and splash screen colours.

### How to test on your phone
Install the new APK over the old one (your data stays). Open each screen; try light and dark theme, Bangla and
English, a wrong PIN on the lock screen, and *Reduce motion*.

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
