# SPEC — Personal money tracker (Android)

Condensed, implementation-facing restatement of the domain model and rules. This file is the
contract the code and tests follow. Where the original prompt and this file disagree, the prompt wins.

## 0. Non-negotiables

| Rule | Consequence in code |
| --- | --- |
| Money is `Long` **paise** | No `Double`/`Float` anywhere in domain, DB or UI math. A dedicated `Money` formatter renders `₹` with Indian grouping (`1,00,000`). |
| Time is epoch millis | Stored as `Long`. Every month/day/weekday decision goes through one `Clock`/zone helper fixed to `Asia/Kolkata`. |
| Offline-only | **No `INTERNET` permission** in the manifest. No network libraries, no analytics, no crash reporting. Backup leaves the app only through the Storage Access Framework (user-picked folder). |
| Generic | No account names, categories, amounts, sender IDs or dates baked into code. Seeds are category *groups* only. Three unrelated people use the same APK. |
| Sideloaded | SMS permissions are acceptable; onboarding must explain Android 13+ "Allow restricted settings". |
| Never lose a payment | A financial-looking SMS from a linked sender that fails parsing lands in **Needs review** with its raw text. Nothing is dropped silently. |

Stack: Kotlin, Compose + Material 3, Room, coroutines/Flow, WorkManager, manual DI via `AppContainer`
(no Hilt), Gradle Kotlin DSL + version catalog, minSdk 26.

## 1. Accounts

`AccountType` = `HUB` | `SPEND` | `CARD` | `CASH`. Several of each type are allowed.

| Field | Notes |
| --- | --- |
| `name` | user text |
| `type` | above |
| `identifierHint` | last-4 or other fragment the bank prints in SMS |
| `openingBalanceMinor` | paise; for `CARD` this is **opening amount owed** |
| `openingDateMillis` | balances are only defined from this instant forward |
| linked senders | separate table `sms_sender` (`senderId`, `accountId`); only linked senders are parsed |

Semantics:
- `HUB` — salary lands here; saving / investing / loan / card payments leave from here.
- `SPEND` — daily spending account.
- `CARD` — credit card. **Balance means amount owed** (higher = worse).
- `CASH` — wallet; manual entry only.

## 2. Transactions — exactly one kind each

```
TxKind = SPENDING | PASS_THROUGH | MOVE | MONEY_IN | ADJUSTMENT
```

- **SPENDING** carries a `CategoryGroup`: `DAILY` | `FUN` | `BILLS` | `ONE_OFF`, plus an optional
  user category inside that group. Counts as own spending.
- **PASS_THROUGH** — paid on someone else's behalf, and the repayment when it arrives. Always
  *shown*, **never** counted as own spending. The repayment is a `PASS_THROUGH` credit, so a settled
  pair nets to zero in the account balance.
- **MOVE** — not spending. `MoveKind`: `HUB_TO_SPEND` | `CARD_PAYMENT` | `SAVED` | `LOAN_PAYMENT` |
  `OTHER_TRANSFER`. `SAVED` covers SIP, wants fund, FD/MOD. A move has `accountId` (money leaves)
  and usually `counterAccountId` (money arrives). `CARD_PAYMENT` is hub → card.
- **MONEY_IN** — `IncomeKind`: `SALARY` | `REFUND` | `OTHER_INCOME`. Lands in one account.
- **ADJUSTMENT** — produced only by nightly reconcile; a signed correction with a mandatory note.
  Excluded from plan-vs-actual, included in balances.

Common fields: `id`, `kind`, `amountMinor` (always positive; direction comes from the kind),
`accountId`, `counterAccountId?`, `occurredAt` (epoch millis), `categoryGroup?`, `categoryId?`,
`moveKind?`, `incomeKind?`, `counterparty?`, `note?`, `source` (`SMS` | `MANUAL` | `ADJUSTMENT`),
`rawSmsId?`, `upiRef?`, `transferGroupId?`, `createdAt`, `needsReview` flag handled by its own table.

### Card rule
Spending on a card counts as spending **on the charge date**, and raises card owed. Paying the card
bill is a `MOVE/CARD_PAYMENT`: hub balance down, card owed down, **no new spending**. Double counting
a card purchase at charge time and again at bill time is the bug this rule exists to prevent.

## 3. Expected balances (running, from opening balance + transactions)

For every account, only transactions with `occurredAt >= openingDateMillis` count.

```
SPEND   = opening + money_in(into this) + hub_to_spend(into this)
                  - own_spending(from this) - pass_through_out(from this)
                  + pass_through_in(into this) - moves_out(from this)

HUB     = opening + money_in(into this)
                  - hub_to_spend(out) - card_payment(out) - saved(out) - loan_payment(out)
                  - spending(from this) - pass_through_out + pass_through_in

CARD owed = opening_owed + spending_charged(to this) + pass_through_out(on this)
                        - card_payment(into this) - pass_through_in(credited to this)

CASH    = opening + money_in - spending - pass_through_out + pass_through_in
```

Generalised implementation (one code path, tested): for non-`CARD` accounts
`balance = opening + credits − debits`; for `CARD`, `owed = opening + debits − credits`, where a
transaction is a **debit** of the account named by `accountId` and a **credit** of the account named
by `counterAccountId`. `ADJUSTMENT` adds its signed amount directly.

## 4. Plan (all user input, one settings screen)

- **Salary**: `netSalaryMinor`, `salaryDay` (1–31, clamped to the month's length).
- **Daily budget by day type**: the user defines day types (e.g. near-office / far-office / Sunday),
  each with a daily amount, and maps each of the 7 weekdays to one day type.
- **Fun**: one pot per month, `funPerMonthMinor`.
  **Fun available (month M) = fun left (M−1) + funPerMonth(M)**, where
  `fun left (M) = fun available (M) − fun actual (M)`. Leftover carries forward; an overspend is
  negative and therefore *reduces* next month. Recursion starts at the first month with data.
- **Recurring bills**: name, `amountMinor`, `accountId`, schedule = `DAY_OF_MONTH(d)` or
  `EVERY_N_DAYS(n, anchorDate)`. Optional **peak-month override**: a different amount for a chosen
  set of months (utilities).
- **Planned moves on dates**: `HUB_TO_SPEND` on salary day, SIP total on its date, EF per month,
  wants fund, loan payment — each with amount and day of month.
- **One-off plan = 0** by definition, so every one-off is drift.

## 5. Plan vs actual (per month, plus "to date" for the current month)

Let `D` = last day of the month, or today's day for the to-date view.

| Group | Plan | Actual |
| --- | --- | --- |
| `DAILY` | Σ over days 1..D of `dailyBudget(dayType(weekday(day)))` | Σ `SPENDING` with group `DAILY` |
| `FUN` | `funPerMonth` (report `funAvailable` and `funLeft` alongside) | Σ `SPENDING` group `FUN` |
| `BILLS` | Σ recurring bills whose scheduled date falls in 1..D (peak override applied) | Σ `SPENDING` group `BILLS` |
| `ONE_OFF` | 0 | Σ `SPENDING` group `ONE_OFF` |
| Total | sum of the four | sum of the four |

`drift = actual − plan` (positive = over). **Pass-through is reported on its own line and never
enters any plan, actual or drift figure.** Moves and money-in are not spending and never appear here.

## 6. Nightly reconcile

Per account the user types the real balance from their bank app. The screen shows
`expected`, `actual`, `difference = actual − expected`. One tap writes an `ADJUSTMENT` for the
difference with a note; alternatively the user leaves it and fixes the underlying entries. Every
check is appended to `reconcile_log` (`accountId`, `expectedMinor`, `actualMinor`, `diffMinor`,
`checkedAt`, `adjustmentTxId?`).

## 7. Capture

1. **Receiver** — manifest-registered `BroadcastReceiver` for `SMS_RECEIVED`; ignores senders not
   linked to an account.
2. **Catch-up scan** — on app open and from a periodic `WorkManager` job, read the SMS inbox
   (`READ_SMS`) from `lastScannedAt` forward, so a receiver that never ran loses nothing.
   Onboarding offers a one-time 30-day backfill.
3. **Parser** — rule-based and pluggable **per sender/account**, regexes stored in the DB with
   generic Indian bank/UPI defaults. Extracts: amount, debit/credit direction, account hint,
   counterparty / UPI id, UPI reference number, available balance (if printed), timestamp.
   A **Test parser** screen takes pasted SMS text, shows every extracted field, and can save a rule
   for that sender.
4. **Needs review** — financial-looking (amount + debit/credit keyword) but unparsed ⇒ row in
   `needs_review` with raw body, sender and timestamp.
5. **Dedupe** — `upiRef` is the primary identity when present. Otherwise: same account + same amount
   + same direction within **±5 minutes** ⇒ the same payment.
6. **Transfer pairing** — a debit in one own account and a credit of the same amount in another own
   account within **±30 minutes** ⇒ suggest `MOVE` and link both rows under one `transferGroupId`.
7. **Ask me** — every new uncategorised debit posts a notification
   ("₹250 to RAJU TEA STALL — what was this?") with action buttons for the two most-used categories
   plus "Other…", which opens a categorize sheet (all kinds, note, "Paid by" account).
   Honours `POST_NOTIFICATIONS`.
8. **Manual entry** — for cash and anything SMS missed.
9. **Onboarding** — requests SMS + notification permissions, detects the blocked state and explains
   App info → ⋮ → *Allow restricted settings*.

`samples/sms_samples.txt`, if present, is the source for parser rules and tests; it is absent in this
repo, so defaults + Test parser + Needs review carry the load.

## 8. Backup

Export every table to JSON (with `schemaVersion`) plus a CSV of transactions, into a SAF folder the
user picks. A daily `WorkManager` job re-exports. Import/restore reads the JSON back, refusing a
newer schema version than it understands.

## 9. Out of scope tonight

Notification listener for GPay/PhonePe payee names · loans (schedule, repaid-to-date counting only
past-dated payments, clears-by date) · goals (EF trigger, EF target = 6 × monthly essentials, wants
fund, net-worth target) · month-end values (FD/MOD, investments, EPF) and
`net worth = spend + hub + FD/MOD + wants + investments + EPF − card owed − loans` (EF is already
inside hub + FD/MOD — never add it twice) · monthly summary rows · CSV import of past months ·
release signing with one fixed keystore so all three phones update in place.
