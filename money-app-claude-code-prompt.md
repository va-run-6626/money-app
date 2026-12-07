# Build: personal money tracker for Android (MVP tonight)

You are building an Android app for me (a Java backend developer) and two friends. It replaces my Google Sheet money tracker. My sheet's problem: I enter every payment by hand each night, so it lags. The app must **capture payments automatically from bank SMS, ask me what each one was for, and keep the plan-vs-actual and balance logic my sheet has.**

Work autonomously through the milestones below. Don't stop for confirmation between milestones; stop and ask only if you are blocked or a decision is irreversible.

## Ground rules
- **Language/stack:** Kotlin, Jetpack Compose + Material 3, Room, coroutines/Flow, WorkManager. Manual DI (a simple `AppContainer`), no Hilt. Gradle Kotlin DSL + version catalog. minSdk 26, targetSdk = latest stable your toolchain supports.
- **Money is `Long` paise.** Never Double/Float. Format as ₹ with Indian grouping (1,00,000).
- **Time:** store epoch millis; all month/day logic in `Asia/Kolkata`.
- **Privacy:** do **NOT** declare the `INTERNET` permission. No analytics, no network libs. All data stays on the phone. Backup goes through the Storage Access Framework (user picks a folder, e.g. Google Drive's provider).
- **Generic:** no personal values hardcoded. Accounts, categories, plan amounts, SMS senders are all user-configured. Three different people will use it.
- **Distribution:** sideloaded APK (not Play Store), so SMS permissions are allowed.
- **Git:** commit after each milestone with a clear message. **Do not add any Claude attribution:** no `Co-Authored-By` trailer, no "Generated with Claude Code" line.
- **Continuity:** keep `PROGRESS.md` at the repo root updated after every milestone (done / in progress / next / known issues), so a new session can resume if this one hits a usage limit.
- Unit-test the parser, dedupe, and every money calculation (JUnit). Run `./gradlew test assembleDebug` before each commit and fix failures.

## Domain model (from my sheet; this is the source of truth for the logic)

**Account types:** `HUB` (salary lands here; saving/investing/loan payments leave from it), `SPEND` (daily spending), `CARD` (credit card, balance = amount owed), `CASH`. A user can have several of each. Each account has: name, type, last-4 / identifier hint, linked SMS sender IDs, opening balance + opening date.

**Every transaction is exactly one kind:**
- **Spending**, in a category group: `DAILY`, `FUN`, `BILLS`, `ONE_OFF`.
- **Pass-through:** paid for others and paid back. Shown, but NOT counted as own spending.
- **Move** (not spending): `HUB_TO_SPEND` transfer, `CARD_PAYMENT` (hub → card), `SAVED` (SIP, wants fund, FD/MOD), `LOAN_PAYMENT`, other transfer between own accounts.
- **Money in:** salary, refunds, other income.

**Card rule:** spending on the card counts as spending **when charged** (card owed goes up). Paying the card bill is a move: hub down, card owed down, no new spending.

**Expected balances** (running, from the opening balances + transactions):
- Spend = previous + money in to spend + hub→spend − own spending paid from spend.
- Hub = previous + money in to hub − hub→spend − card payment − saved − loan payment − spending paid from hub.
- Card owed = previous + spending on card − card payment.

**Plan (all user inputs, one settings screen):**
- Net salary, salary day.
- Daily budget by day type: user defines day types (e.g. near-office / far-office / Sunday) and maps weekdays to them.
- Fun per month (one pot). **Fun available = last month's Fun left + this month's Fun; Fun left carries over, and overspend reduces next month.**
- Recurring bills: amount, account, and a date of month or a repeat every N days. Utilities can have a different amount in peak months.
- Planned moves on dates: hub→spend on salary day, SIP total on SIP date, EF per month, wants fund, loan payment.
- One-off plan = 0.

**Plan vs actual (per month, and "to date" for the current month):** Daily (plan = sum of daily budgets for days so far), Fun, Bills, One-off, Total own spending; Drift = actual − plan (+ = over). Pass-through is shown separately and never counted.

**Nightly reconcile (replaces my 11:15 pm check):** for each account, I type the real balance from the bank app. The app shows expected vs actual and the difference. One tap adds an adjustment transaction with a note (or I go and fix the entries).

## Capture design
1. **SMS receiver:** a manifest-registered `BroadcastReceiver` for `SMS_RECEIVED`. Only process SMS from senders linked to an account.
2. **Catch-up scan:** on app open and in a periodic WorkManager job, read the SMS inbox since the last scanned timestamp (`READ_SMS`), so nothing is missed if the receiver didn't run. Onboarding offers a one-time backfill of the last 30 days.
3. **Parser:** a rule-based, pluggable parser per account (regexes stored in the DB, with sensible generic defaults). Extract: amount, debit/credit, account hint, counterparty / UPI ID, UPI reference number, available balance if present, timestamp. Include a **"Test parser" screen** where I paste an SMS and see what was extracted, and can save a rule for that sender.
4. **Never lose a payment:** an SMS from a linked sender that looks financial (amount + debit/credit keyword) but fails parsing goes into a **Needs review** inbox with the raw text, never dropped.
5. **Dedupe:** UPI ref number is the primary key when present; otherwise same account + same amount + same direction within ±5 minutes = same payment.
6. **Transfer pairing:** a debit in one own account and a credit of the same amount in another own account within ±30 minutes → suggest "Move" and link them as one transfer.
7. **Ask me:** for each new uncategorized debit, post a notification, e.g. "₹250 to RAJU TEA STALL — what was this?". Action buttons: my two most-used categories + "Other…" (opens a quick categorize sheet with all kinds, a note field, and "Paid by" if needed). Respect `POST_NOTIFICATIONS`.
8. **Manual entry** for cash and anything SMS didn't catch.
9. **Onboarding/permissions screen:** request SMS + notification permissions. Detect when they are blocked and explain Android 13+'s "Allow restricted settings" step for sideloaded apps (App info → ⋮ → Allow restricted settings).

SMS samples: if `samples/sms_samples.txt` exists in the repo (my real SMS, with account numbers masked), build parser rules and tests from it. If it doesn't, use generic Indian bank/UPI patterns, and rely on the Test parser screen + Needs review inbox.

## Milestones (tonight, in order)
- **M0** Project scaffold, build passing, README with build + install (`adb install`) steps, PROGRESS.md.
- **M1** Room schema (accounts, categories, transactions, transfers, plan items, parser rules, reconcile log), repositories, seeded default category *groups* (no amounts), manual entry, transaction list.
- **M2** SMS capture: receiver, catch-up scan, parser + tests, Needs review inbox, dedupe, transfer pairing, categorize notification, Test parser screen, onboarding.
- **M3** Accounts screen: expected balances + nightly reconcile with adjustments.
- **M4** Plan settings + Month view (plan vs actual, drift, Fun carry-over) + a Home dashboard: this month's drift by group, uncategorized count, each account's expected balance, days to next salary.
- **M5** Backup: export all data to JSON (plus CSV of transactions) into a user-picked SAF folder; daily automatic export via WorkManager; import/restore from JSON with a schema version.

## Later (do NOT build tonight; list in PROGRESS.md as next)
Notification listener for GPay/PhonePe/Slice payee names · Loans (schedule, repaid to date counting only past-dated payments, clears-by date) · Goals (EF trigger, EF target = 6 × monthly essentials, wants fund, net-worth target) · Month-end values (FD/MOD, investments, EPF) and **net worth = spend + hub + FD/MOD + wants + investments + EPF − card owed − loans** (EF is part of hub + FD/MOD, don't add it twice) · Summary (one row per month) · CSV import of past months from my sheet · release signing with one fixed keystore so updates install over the old app on all three phones.

## Start
Read this whole prompt, write `SPEC.md` (your condensed understanding of the model and rules above) and `PLAN.md` (tasks per milestone), then begin M0.
