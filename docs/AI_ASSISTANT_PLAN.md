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
- The usage page shows how many tokens were read from the provider's cache (`ai_usage.tokens_kept`, database version 12).
- Since 0.38.0 the AI itself picks the rules it needs: see the next section.
- **Measured with a real AI** (`AgentTalkLiveTest`, `UnderstandingLiveTest`; both skipped without a key; the service used was a
  third-party one, so the quality of its models may differ from the originals): "what happened today" fell from 23,000-35,000 tokens
  to about 9,500-14,000; twelve talks from about 256,000-292,000 to 168,000-184,000; the entry sentences use about 20% fewer. Right
  entries out of 42: 34-38 before, 37-39 after.

### One AI, rules in parts, the AI picks them (0.38.0)

- **`Rules.kt` holds all the instructions in parts:** the core (who it is, the JSON form), an index of what it can do with one line
  for each tool, the everyday rules (money, shopping, tasks, notes, ideas), and parts of their own: `LOGIN`, `PHONE_LOCK`, `TEACH`,
  `ANSWER`, `CHANGE`, `CARDS`. The first call has the core, the index and the everyday rules, with the user's lists.
- **The AI says what it needs.** `{"more":["login"]}` or `{"look":[...]}` brings that part, and the next call has only it, not the
  everyday rules (`"adds":true` keeps those too). The phone no longer guesses from words which rules go along. It opens a part by
  itself only from what is certain: cards on the screen, items just shown, a password it has hidden.
- **What goes with which part:** the Vault's names only with `LOGIN` (or through the `list_vault` tool), the set locks only with
  `PHONE_LOCK`, accounts, categories, habits and corrections only with the everyday rules. Of the misheard names only those that
  sound like something in the message go along; 14 habits and 8 corrections (was 30 and 12), no name twice.
- **A second call only when the answer cannot be used.** Read as they are: words without JSON, a comma too many, one value where a
  list was asked for, `"remind":"10:00"`, a login without `login` around it, a change among the actions. Left out silently: a
  question or a sentence in mixed scripts beside a good card, unknown item codes.
- **Asked about once,** because something would be lost: an amount from the message that is in no action, a price on something for the
  shopping list (mostly bought already, so it is an expense), a field the AI made up, rules asked for and then not used.
- **The AI does not add up.** Every price said is an entry of its own.
- A quick answer is cut off at 8,000 tokens (was 16,000), so one that thinks on and on is not paid for to the end.
- Some third-party services count what is read from the cache twice (once in the plain number); `ClaudeProvider.sent` notices it and
  the usage page shows the real number.
- **Measured** (2026-12-26, `UnderstandingLiveTest` with `LIFORA_AI_TALK=1` for the talk and without it for the Inbox, `AgentTalkLiveTest`;
  `LIFORA_AI_ONLY` is a file with a regular expression; the same third-party service as before, whose answers differ from run to run):

| | 0.37.2 | 0.38.0 |
|---|---|---|
| Instructions of an entry, invented user with full lists | 6,046 | 3,094 |
| Instructions of the call that answers after a look | 3,012 | 1,255 |
| 81 sentences in the talk, right | 69 (one run) | 71 to 78, on average 75 (five runs) |
| 81 sentences as the Inbox, right | 73 (one run) | 77 (two runs) |
| 25 talks, right | 22 (one run) | 22 to 25, the last one 25 (five runs) |
| 25 talks, tokens in (counted once) | 181,000 | 114,000 to 127,000 |

### Long lists: the phone picks, the AI can look (0.39.0)

- **Up to 15 people, projects, other names or skills go along whole,** in the part that is kept for the next message. Of a longer list
  only what sounds like something they said (`Picker.named`, up to 12), after the kept part, so that the kept part stays the same from
  message to message. Of more than 15 skills: the six used most, and up to six that share a word or a meaning with the message.
- **`Names.sounds`** gives how a word may sound, the same for Bangla and English spelling ("জেমিনাই" is Gemini). It lets through too
  much rather than too little and decides nothing. On 30 invented sentences with 120 names it found all 30 names, on average less than
  four names a sentence; the comparison used before found 14 of the first 25 (`PickerTest`).
- **What the phone did not pick can still be reached:** in a talk with `{"look":[{"tool":"find_name"}]}` and `list_skills`, which go on
  with the same rules and do not count as a look at their data. In the Inbox, and when the AI gives a name in place of a project's code,
  the phone finds the project by its sound.
- **Earlier entries, corrections and memories** are compared without their endings and with the dictionary of `Concepts`, so "মাছের"
  finds "মাছ" and "ইন্টারনেট" finds "ওয়াইফাই".
- **The usage page shows one message as one row** (`UsageTurn`): all its steps, what was sent and what came back, and what of it was
  at the cache price. Kept for it in `ai_usage`: an id made up for the message, the step, and the job it was for; nothing of the words.
  A talk counts as the assistant also where the models of the Inbox did the work.
- **Measured** with Claude Haiku 5.5, 39 people, 20 projects, 32 other names and 16 skills, all invented. `LIFORA_AI_LONG=1` gives the live
  tests these lists, `LIFORA_AI_LONG=all` sends them whole. Picked / whole: 91 commands, two runs each, 175 / 171 of 182 right, about
  3,030 / 3,660 tokens in the first request; 25 talks, 25 / 25 right, 5,000 / 6,020 tokens sent per talk. In money it is about the same,
  because the whole lists were read at the cache price and the picks are not. The gain is that nothing grows with the lists.
- What varies most is the reply: the median is about 400 tokens, one in five is over 1,000, because the AI thinks first.
- **A person written in the other alphabet** is the one they have ("নাইম" is Nayeem), a project may be meant without its name (the doctor,
  for "মায়ের চিকিৎসা"), and a sum said without "টাকা" ("আর আজকে সাত হাজার") is noticed when the AI leaves it out.
- **A slip in the JSON costs nothing (0.39.1).** "আজকের কি কি কাজ ছিল?" took four calls and 19,735 tokens on a phone: the last one, with every
  rule for entries, because the answer before it could not be read. In the stored replies of the live tests the AI left out a quote, closed a
  bracket twice or put a backslash before a comma. `JsonMend` reads those on the phone. A reply that was cut off is still asked for again, as
  an entry could be missing in it; for an answer to a question that goes without the rules for entries, and at low effort the first time.
- `list_tasks` for today brings the first five late and undated tasks along, so the AI has no reason to look a second time.
- Between midnight and four the AI is told that "today" in a question about what was done is the day that just ended.
- **Today goes along (0.40.0).** How today and yesterday stand (`AssistantTools.glance`) goes with what is said to the assistant, so a question
  about them mostly takes one call. Measured with Claude Haiku 5.5: 91 of 91 commands and twice 25 of 25 talks right, 3,440 tokens for a
  command and 4,290 to 5,250 for a talk (median, sent and received). Fewer earlier entries, corrections and memories go along.
- **Two steps: sort first (0.42.0).** A first request of about 550 tokens only asks the AI what sorts of things a message holds (`Rules.sorter`,
  `Sort`); then only the rules and lists for those go along, each in full (`Rules.everyday(sorts)`). Unsure, unreadable or something rare: every rule,
  as before; the AI can still ask for all (`{"more":["all"]}`), and an action of another sort brings them too. Cards on the screen skip the sorting.
  Measured with Claude Haiku 5.5: talking 90 and 90 of 91 commands and 25 and 24 of 25 talks, about 2,300 tokens for a command (3,340 before, and
  one in ten took 7,000, now 2,500) and 3,400 for a talk (4,560); Inbox 88 and 87 of 91 at about 1,900. A command takes 1.3 s in place of 0.85 s.
  The last two examples in the sorter came after these runs and were only measured in part: the key ran out. Money left: long rules mostly came
  from the cache before, so the price falls less than the tokens.
- **Thinking off with other services (0.42.0).** OpenRouter `reasoning.enabled=false`, NVIDIA `enable_thinking=false`, others `reasoning_effort`,
  Gemini `thinkingConfig`; one that refuses (HTTP 400 or 422) is asked without, and that is remembered. Not tried with a real key.
- **No hidden thinking for a first answer (0.41.0).** `ClaudeProvider` turns it off for quick requests, for models that allow it (Claude Haiku 5.5);
  it stays on where an answer has to be put right (`careful`). Measured with the final rules: 90 and 89 of 91 commands, 25 and 23 of 25 talks right
  (three runs before that: 90, 87, 88 and 24, 25, 24); a reply takes about 60 tokens in place of 250, a command 0.85 s in place of 1.5 s.
  Weak spots: what is late is not always named when they ask what is left, and an unknown project is not always asked about.
- **Lists of more than 6 are picked from (0.41.0)**, before it was 15.
- **What was sent, by its parts (0.41.0):** `ai_usage.shares` (schema 14) holds about how many tokens were rules, lists, memory, today, their words
  and things looked up. Only sizes, never any text; divided by length, so approximate.
- **Short rules were tried and are not used** (`Rules.brief`, `LIFORA_AI_RULES=brief` in the live tests). The shortest took 2,240 tokens a command
  but got 75 of 91 right; with the kinds explained in full 2,650 tokens, 83 to 85 of 91 right and 22 of 25 talks.
- Answers after a look, and later words of a talk, were always asked for at medium effort, though the live tests measured low. Now they are
  low as well; only a correction is asked for with more thought.
- **Embeddings** are left for later: they help where the words differ and the meaning is the same (many notes, old talks, more than 40
  memories). They do not help with days, sums and lists of tasks, which the phone looks up exactly. Before that: a small model tried
  on Bangla, on the phone, without anything from the Vault.
