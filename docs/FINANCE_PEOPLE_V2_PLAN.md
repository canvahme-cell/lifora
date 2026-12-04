# Finance & People V2: plan (milestone 1F)

Status: **built in version 0.5.0** (except the items listed as "later" in section 7).

Your decisions:
- Business is chosen first; the account list shows only that business's accounts (plus shared ones).
- Paying a business expense from personal money: yes → "Other account…" in the form.
- Stock tracking: not needed (items keep prices only).
- Statement sharing: all ways (WhatsApp/text, image, PDF).
- Secrets: sync 100% end-to-end encrypted (with 1E), and Lifora becomes the phone's autofill service (own milestone).

## 1. What changes for you, in one sentence each

| Today (0.4.0) | After V2 |
|---|---|
| Tapping an account or business opens its **edit form** directly | It opens a **detail page** (balance, transactions, actions); editing is a separate button |
| Opening balance can be changed anytime, silently changing every total | Opening balance is **locked once the account has transactions**; corrections are made with a visible **balance adjustment** entry |
| Business is chosen separately from the account | Choosing an account **fills in its business** automatically (you can still change it) |
| Transfer and business transfer exist but are not explained | Clear **"Move money"** flow with an explanation of what it does to profit and capital |
| People = name, phone, relation, note (+ address since 0.4.0) | People = a small **contact card + relationship history** (customer, supplier, family, staff…) |
| Income / expense only | **Sales & purchases** with items, quantity, cost, credit and profit per sale (light CRM) |

## 2. What "People" is for

People is the **one list of everyone money or life connects you to**: customers, suppliers, family, friends, staff,
doctors. A person is entered once and then used everywhere:

- in transactions ("paid Karim for fish feed"),
- in dues ("Rahim owes me ৳5,000"),
- in sales and purchases (who bought, who supplied),
- in health (family members' records), tasks, notes and links.

The person page then answers: **who is this, what is our history, and who owes whom how much and why.**

### Person page V2
- Header: photo/initials, name, roles (Customer, Supplier, Family, Staff, Friend, custom), call / WhatsApp / SMS buttons.
- Contact: phones (several), address, area/city, NID or trade licence number (optional), notes.
- Balance card: **they owe me / I owe them**, per business, with the reasons (each due listed with its "what for").
- Tabs: Dues · Sales/purchases · Transactions · Tasks & notes · Files.
- Actions: Add due, Record payment, New sale, New purchase, Add note.
- "Statement": a printable/shareable list of all entries and the running balance (for settling accounts with a customer).

## 3. Accounts and business units: detail pages instead of direct edit

### Account page
- Big current balance, opening balance (small, with a lock icon), currency.
- This month: money in / money out.
- Transaction list for this account, with a running balance.
- Actions: Add expense, Add income, **Move money** (transfer), **Adjust balance**, Edit details (name, type, colour,
  default business), Archive.

**Opening balance protection**
- While the account has no transactions, the opening balance can be edited.
- Once it has transactions, the field is locked. If the real balance differs (for example cash counted at night),
  you use **Adjust balance**: you type the real balance, Lifora records a "Balance adjustment" entry for the difference.
  It is visible in history, does **not** count as income or expense, and can be undone by deleting it.

### Business unit page
- Profit this month / year, income, expense, money owed to and by this business, stock value (when sales are used).
- Its accounts (accounts whose default business is this one) with balances.
- Its transactions, dues, projects.
- Actions: Add income, Add expense, New sale, New purchase, Move money (owner draw / investment), Edit, Archive.

## 4. Account → business auto-select
Every account has a **default business** (for example "bKash Fish" → Fish business). In the transaction form:
1. You choose the account → the business switches to that account's business.
2. If you change the business by hand, Lifora keeps your choice for that entry.
3. Accounts with no default business (for example "Cash in hand") keep the business you chose last.

## 5. How moving money works

There are three different things, and Lifora keeps them apart so profit stays correct:

| You do | Lifora records | Balances | Profit | Owner's capital |
|---|---|---|---|---|
| bKash → Bank (same owner, same business) | **Transfer** | bKash −, Bank + | no change | no change |
| Fish business cash → your personal wallet | **Owner draw** (business → personal) | business account −, personal account + | **no change** (it is not an expense of the business, and not income for you) | Fish capital − |
| Personal money → Fish business | **Owner investment** (personal → business) | personal −, business + | no change | Fish capital + |

- A transfer only moves money between your own pockets: total cash stays the same.
- An owner draw or investment moves money **between businesses** (Personal is also a "business"). It changes how much
  of your money is in each business (capital), but it is never counted as income or expense, so each business's
  profit stays true.
- Different currencies: you enter both amounts (for example $100 → ৳12,250); the rate is saved with the entry.
- The "Move money" screen asks only: **from which account, to which account, how much.** Lifora decides
  transfer vs. owner draw/investment automatically from the two accounts' businesses and explains it under the button.

## 6. Sales, purchases and profit (light CRM)

For your businesses (Fish, Chador, Shop…):

- **Items/stock** per business: name, unit, sale price, cost price, current stock (optional). Linked to Price Book products
  where useful.
- **Sale**: customer (person), items × quantity × price, discount, paid now (to which account) and **credit** (the rest
  becomes a due "Rahim owes ৳2,000 for 20 kg fish on 4 Dec"). Profit of the sale = sale price − cost of the items.
- **Purchase**: supplier, items, paid now / on credit (a due you owe), stock goes up, cost price updates (average cost).
- **Reports**: sales and profit by business, by customer and by item; top customers; who owes most and since when;
  stock value; supplier totals.
- Existing income/expense entries keep working; sales/purchases simply create them (plus dues) automatically.

## 7. Remaining 1B updates (polish list)

Done in 0.5.0: 1 (detail pages), 6 (CSV export). Payment delete already existed. Later: 2 (edit a payment), 3, 4, 5, 7, 8.

1. Account / business / category detail pages (above).
2. Edit and delete of a due payment (today a payment can only be removed with the whole due).
3. Transaction list: filters by account, person, category and amount range; sort; date range other than month.
4. Recurring transactions (rent, salary, subscriptions) with reminders.
5. Budgets per category / business with a monthly progress bar.
6. Export transactions to CSV (full JSON/CSV export comes in 1E).
7. Reports: per-account report, comparison of two periods, cash-flow (in vs. out by account).
8. Exchange rate history (today only the latest rate is kept).

## 8. Proposed order (one build at the end)

1. Data: account `locked opening balance`, ADJUSTMENT transaction type, person roles/phones, items, sales, purchases
   (DB v4 migration; your data is kept).
2. Account and business detail pages, Move money, Adjust balance, auto business.
3. People V2 (person page, roles, statement).
4. Sales/purchases/items and their reports.
5. Polish list items 2–6.
6. Tests for every money rule (transfers never change profit, owner draw changes capital only, credit sale creates a due,
   sale profit = price − cost).

## 9. Questions for you (answer whenever you are ready)
1. Should "Move money" between a business account and a personal account always be treated as owner draw/investment,
   or do you sometimes pay a business **expense** from a personal wallet? (Then Lifora would offer "Business expense paid
   from personal money" as a third option.)
2. Do you want stock (quantity on hand) tracking, or only sales/purchases with profit?
3. Statement sharing: as an image, a PDF, or WhatsApp text?
