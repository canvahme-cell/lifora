# Lifora as a personal assistant: plan

Status: proposed 2026-12-24, nothing implemented. Goal: the user speaks casually; Lifora understands the intent and
proposes finished entries in the right place, instead of copying the sentence.

## What the code does today (checked by running the user's own sentences)

1. **The sentence becomes the title.** `SmartBrain.analyze` sets `title = lines.first().take(80)`; `accept` writes that
   title as the transaction note / task title.
2. **AI is skipped exactly when it is needed.** `AiHelp` calls the AI by itself only for a voice text with
   `confident == false`. Confidence is about the *kind* only: the shrimp sentence scores 0.95, so no AI.
3. **The cleaned text is lost again.** `InboxScreen` (OpenEditor) passes `item.text` as the money note; `accept` uses
   `item.text` as a loan's reason; `AssistantTools.propose` re-analyses a short text on the phone and drops what the
   model understood.
4. **The AI's answer format is too small** (`InboxProposal`): one item only, no time, no "keep reminding", no shopping
   items, no account / business, no "I am not sure".
5. **Several things in one sentence lose data.** "চিংড়ি ৪৫০ আর রিকশা ৬০ টাকা, আর রাতে নাপা কিনতে হবে" gives ONE expense
   of 60; 450 and the medicine disappear. `Diary.split` does not split it.
6. **"Until I buy it" is not possible.** `accept` never sets `TaskData.insist`; insisting stops after `insistFor`
   (60 min default, 120 max). `ReminderScheduler` knows tasks, medicines, habits and prayers, not bazar items or trips.
7. **Learning is shallow.** The brain learns word -> kind / category / place. Edits to title, account or time after
   saving teach nothing, and the AI is told nothing about the user.
8. **Vault.** "ইউজার নেম" in two words leaks "নেম" into the username (tokens come from the raw text, not the collapsed
   one); letters said aloud are romanised by sound (এইচএম -> eichem); parsed values are not shown before the Vault opens.
9. `AiPrices` has no entry for current Sonnet / Gemini / OpenRouter models, so their cost shows as 0.

Safe already: the assistant's tools and search never read the Vault; the database is encrypted.
Gap: a password typed or said in the *Assistant chat* is kept in chat history (`chat_message`).

## Design

**One understanding core** (`core:ai`, `Understanding`) used by capture, voice, Inbox, bubble and Assistant.

- Input: text + today/time + compact context (accounts, businesses, categories, people, open bazar list, medicines,
  matching personal examples). Never Vault content.
- Output: a *list* of typed actions via tool/JSON schema, validated on the phone:
  EXPENSE, INCOME, TRANSFER, LEND, BORROW, TASK, BAZAR(items, when), MEDICINE, HEALTH, NOTE, IDEA, HABIT_CHECK,
  DONE(item), LOGIN, QUESTION. Common fields: title, note, amount, date, time, remind{style, every, until},
  account, business, person, category, `unsure[]`.
- Phone checks after the AI: every number must occur in the spoken text (or be a stated sum), dates valid, ids exist,
  title is not the whole sentence. A failed check -> one retry on the stronger model, then ask the user.
- `accept` takes the typed action; no path may fall back to raw text silently. The original sentence is kept behind
  "what I said", not in the note.
- Works without network: the phone rules still run, with better clean-up of filler words.
- Secrets are detected on the phone first. Not sent to AI unless the user presses Optimize; never logged, never in chat
  history, never in personal memory.

**Models:** Claude Haiku 5.5 first, Sonnet 5.6 for retries / hard sentences, OpenRouter free model as fallback,
Gemini for speech. Existing monthly caps stay. Add missing prices.

**Personal memory** (encrypted, on the phone): not model training. Stores corrections as (phrase -> what the user
changed), frequent choices (shop -> account, person -> relation, usual times) and stated preferences. Only the few
relevant lines go with a request. Screen "What Lifora knows about me": view, edit, delete, off.

**Reminders:** `remind{every, until: DONE}` for tasks and bazar lists; stops when ticked, pauses in quiet hours, prayer
and calls, continues next morning; buttons Bought / Later / Not today. Ticking all items ends it and offers the expense.

## Stages (each its own branch, APK and user test)

0. User tests #117 -> merge to main.
1. `feature/ai-understanding`: core, several actions, clean notes (finding 1-5, 9), review cards, vault fixes (8),
   chat secret guard. Test set of the user's real sentences.
2. `feature/ai-reminders`: tasks + bazar from speech, until-done reminders (6).
3. `feature/ai-memory`: personal memory and corrections (7).
4. `feature/calc-keypad` (done 2026-12-24): calculator keypad (`core/ui/CalcKeypad.kt`, sums in `core/common/Calc.kt`) for every decimal field. No AI.
5. `feature/auto-lock` (done 2026-12-24, on top of 4): timer / set times via Accessibility `GLOBAL_ACTION_LOCK_SCREEN` (Android 9+), `core/data/lock/PhoneLock.kt`. By voice or chat: kind `PHONE_LOCK` (`core/model/smart/LockAsk.kt`); the AI is told which locks are set, so it can move or call one off.
6. `feature/ai-everywhere`: health, loans, habits, projects, links, documents; morning / evening check-in; the
   assistant may edit or complete items after a confirmation.

**Release gate:** a fixed set of about 100 real sentences (anonymised) with expected results. Amounts: no wrong number
may be saved. Kind and place: at least 95%. Runs against recorded answers in CI; live run by hand (costs money).

## Open decisions
- AI runs by itself after voice / typed capture (today: Optimize is a manual button by the user's rule).
- Save straight away with Undo, or always confirm.
- Medicines to buy: bazar list with a reminder, or a task.
- Quiet hours for until-done reminders.

## Decision rule and status (2026-12-24)

**Rule:** with an AI account set up, the AI decides what a text is; no keyword decides it. All instructions live in one
prompt (`core/ai/Understanding.kt`), filled with the user's own accounts, businesses, categories, people, rules and latest
entries. The phone only checks the form of the answer, shows it, and saves what the user confirms.

What the phone still recognises itself, on purpose:
- a password, PIN or key, which is replaced by a mark before the text goes to the AI, and never lands in the Inbox;
- a bank or wallet message (fixed format), the user's own rules, and a bare link;
- everything, by word rules, only when no AI account is set up.

**Stage 1 (done, needs a test on the phone with real sentences):** several entries from one sentence, bazar list with a
reminder, short titles instead of the whole sentence, correctable cards, the same reading in the Inbox, the assistant's
own fields for its offers, logins kept out of the chat history.

**Next:** stage 2, a reminder that really goes on until done (today "until done" rings for one to two hours).

### Measured with a real AI (2026-12-24)

36 real sentences (`UnderstandingLiveTest`, run with LIFORA_AI_KEY_FILE). Haiku 5.5 went from 28 to 32-34 right after the
day table, the spoken-number check and the "send it back" checks; about $0.0003 a sentence, about one second. The wording was
tuned on these same sentences, so new ones may do a little worse. Still weak: medicine names said without a pause, and
spelled usernames (always shown for checking before the Vault). A third-party service that answers "rate limit" as normal
text is now treated as busy, and the next model is tried.

### Where money goes (2026-12-24)

One class decides it, `core/model/.../smart/MoneyPlace.kt`; cards, Inbox, assistant and saving all use it, so what a card
shows is what is saved. Order: said or picked by the user, their rule for the category, a clear habit (3 or more of the
latest entries and two thirds of them), their defaults (Finance > Accounts > Default accounts). An account or business that
was named but is unclear is asked on the card. Three equal moves of a category offer a rule. Corrections of the AI's cards
are kept (never logins) and given back to it, those about the same words first. The new prompt has not been measured with a
real AI yet.

### Into the Vault, never out of it (2026-12-25)

- **What the AI sees:** the words with every password, PIN and key replaced by a mark (`SecretDetect.mask`). The phone puts
  the values back, only into a login. A mark the AI leaves out still becomes a Vault card. A password said aloud is turned
  into typed letters by the phone (`BanglaLatin.typed`), which is rougher than the AI was ("সানি" is sani, not sunny).
- **What the AI says:** kind SECRET also covers facts about a key that was not said. It names the project, service, purpose
  and section; of the Vault it only knows names (next part).
- **Where it goes:** `core/model/.../secrets/VaultPlacer.kt`, on the phone, after unlocking. Same project and section: added
  there, old and new value side by side. Project only: a new section. No project: a new one. Several fit: the user chooses.
  `VaultIntakeScreen` shows it before anything is saved. Staged logins live in memory for at most 15 minutes.
- **Names:** the user's projects, people, accounts and businesses, and names they confirmed, are given to the speech AI and to
  the understanding (never anything from the Vault). An unknown name stays as heard and is asked about on the card; the answer
  is kept in the encrypted brain file (`BrainState.names`), never when it has digits or signs in it.
- The new prompt has not been measured with a real AI yet.

### A talk instead of one answer (2026-12-25)

- **Screen:** `feature/inbox/TalkScreen.kt` (state in `Talk.kt`). The first words become a message, Lifora answers with a line,
  cards, and at most two questions with answers to tap. Answers and corrections are tapped, typed, spoken or made on the card.
  Spoken, shared and copied words are sent by themselves; typed words wait for Send. Without an AI the old screen stays.
- **What the AI gets each time:** the talk so far, the cards as they are now (own changes included), what was saved in the last
  half hour, and the new words. It gives back only what changes; the phone merges it (`Understanding.merge`): an account the user
  picked, a password on a card and names they put right stay. "Save it" only works when that answer changes nothing.
- **Names in the Vault:** `VaultOutline`, titles of entries and parts and which built-in places are filled. Never a secret, user
  name, note or a field's own name; titles that look like an address, a number or a key are left out. Made while the Vault is
  open, kept encrypted on the phone, switched off in the Vault's settings. If a project of the Vault is named and the AI leaves
  it out, it is asked once more. The user asked for more on 2026-12-25: open facts in built-in
  places (`VaultOutline.OPEN`: website, package, repository, provider…) are given too, without log-in or question parts. If the
  names were never read, the talk offers it: a fingerprint or the master password reads them and the Vault stays locked. The
  Vault's key itself is never kept open for the talk.
- **Careless answers are sent back once:** half Bangla, half Latin words, two questions in one, a question without options.
- **New things:** a project, account or business is opened when the card is saved, and only if the user wanted it.
- **Memory:** `TalkMemory` keeps an unfinished talk for 30 minutes, in the app's memory only and never with a login in it. The
  history is described in the next part.
- Measured with a real AI since: see the last section.

### A personal assistant: answers, history, memory, skills (2026-12-25)

One engine (`Understanding.hear`) and one screen (`TalkScreen`) serve the popup and the AI section. The old `ask` loop and its
offer cards are gone.

- **Answers:** the AI may give `look` (tools of `AssistantTools`, which only read). The phone runs them, replaces every
  `[[type:id]]` with a short code (r1, r2…) and asks again, five rounds at most. An answer in plain words without having looked
  is sent back once. Figures in `show` that are not in what was found are dropped; rows show the live record, not the AI's words.
  After a look the models chosen for "Assistant" answer. A plain entry is still one call to the "Inbox" models.
- **Changes:** `change` (DONE, REOPEN, MOVE, REMIND) is for tasks, and ticks for habits, always after the user's yes.
- **History:** `TalkStore`, tables `chat_thread` and `chat_message` (database version 11), on this phone only and in the full
  Drive backup. 90 days by default (30, 365, always); pinned talks stay. What was said about a login becomes one mark. Talks from
  before this version are read too, and go by the same rule.
- **Memory:** `ai_memory`. "Remember this" is kept at once; something the AI noticed is asked first, and not again after a no.
  Up to 20 that fit go with a message. Nothing that `SecretDetect` finds is kept. It can be switched off.
- **Skills:** `ai_skill` and `ai_skill_version` (last 20). The AI sees name and when; the full text is sent when it picks one or the
  user runs it. Six come with the app (`BuiltInSkills`); a deleted one stays away. The AI offers one when the phone finds similar
  requests in the last 30 days. Skills cannot reach the Vault, and what they change still needs a yes.
- **Locked app:** the popup shows nothing of the talk and offers the fingerprint first. Notes the user locked are named, never read.
- Measured with a real AI since: see the last section.

### What goes to the AI, and what it costs (0.37.1)

- **The last four lines** of the talk go with a message (`PastTalk.SENT`), with the open cards and the items last shown. For
  anything earlier the AI uses `past_talk` once, with words or a time; the phone looks in this talk first, then in the kept ones
  (`TalkStore.past`), and gives only the lines that fit, each with its answer. Going back four by four would send the long
  instructions again at every step, which costs far more than the lines. Nothing about a login is in what is found.
- **The app's data comes from the app,** not from old talks; an answer that rests only on an old talk says so.
- **The instructions go from what never changes to what changes each time** (`Understanding.Brief`): rules and tools, the user's
  lists and skills, then what fits these words and the clock. Claude is asked to keep the first two for five minutes
  (`cache_control`); reading them back costs 1/20 of the price (Haiku 1/10), keeping them 1/4 more once. The usage page counts it so.
  Never put the time or anything of the message in the first two parts.
- **Only the rules that are needed go along (0.37.2,** `Understanding.Told`**):** the core first, then the rules for adding, then those
  for logins. Once the AI has looked something up, the answer goes without the rules for adding, the categories, habits and
  corrections, unless there is a card on the screen or the AI said `"adds":true`. If it still wants to add something, it is asked once
  more with the rules. The rules for logins go along when the phone sees a login, or once the AI gives a SECRET. The core comes first
  in every case, so what Claude keeps of it serves both.
- The usage page shows how many tokens were read from the provider's cache (`ai_usage.tokens_kept`, database version 12).
- A question without a number in it starts without the rules for adding too; the AI asks for them (`"adds":true`) when it needs them.
- **Measured with a real AI** (`AgentTalkLiveTest`, `UnderstandingLiveTest`; both skipped without a key; the service used was a
  third-party one, so the quality of its models may differ from the originals): "what happened today" fell from 23,000-35,000 tokens
  to about 9,500-14,000; twelve talks from about 256,000-292,000 to 168,000-184,000; the entry sentences use about 20% fewer. Right
  entries out of 42: 34-38 before, 37-39 after.
