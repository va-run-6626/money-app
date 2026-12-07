# PLAN — milestones and tasks

Status lives in `PROGRESS.md`; this file is the task breakdown. Every milestone ends with
`./gradlew test assembleDebug` green and one commit (no Claude attribution in messages).

## M0 — Scaffold
- [ ] Gradle Kotlin DSL build with `libs.versions.toml` version catalog, `:app` module, Compose + M3,
      Room with KSP, coroutines, WorkManager, JUnit. minSdk 26, latest stable target.
- [ ] `AndroidManifest.xml` with **no INTERNET permission**; single `MainActivity`.
- [ ] Manual DI skeleton: `MoneyApp : Application` holding `AppContainer`.
- [ ] Theme (Material 3, dynamic colour), app scaffold with bottom navigation placeholders
      (Home · Transactions · Accounts · Month · Settings).
- [ ] `README.md`: build, `adb install`, SMS/notification permission notes, restricted-settings step.
- [ ] `PROGRESS.md` seeded. `.gitignore` for Android/Gradle/IDEA.
- [ ] Build passing → commit.

## M1 — Data layer and manual entry
- [ ] Money: `Long` paise value helpers + Indian-grouping `₹` formatter, parser for user input.
- [ ] Time: `MoneyClock` pinned to `Asia/Kolkata`; month ranges, day-of-month, weekday helpers.
- [ ] Room entities: `account`, `sms_sender`, `category`, `transaction`, `transfer_group`,
      `plan_*` (salary, day type, weekday map, fun, bill, planned move), `parser_rule`,
      `needs_review`, `reconcile_log`, `scan_state`, `kv_settings`.
- [ ] Converters for enums, indices on `occurredAt`, `accountId`, `upiRef` (unique where present).
- [ ] DAOs returning `Flow`, repositories (`AccountRepository`, `TransactionRepository`,
      `PlanRepository`, `CaptureRepository`), seeded **category groups only** — no amounts.
- [ ] Manual entry screen: kind → account(s) → amount → date/time → category/note; validation.
- [ ] Transaction list: grouped by day, kind/account chips, running day totals, edit + delete.
- [ ] Unit tests: money formatting/parsing, month arithmetic, repository insert/flow behaviour.
- [ ] Build + tests green → commit.

## M2 — SMS capture
- [ ] `SmsParser`: rule-based, regex rules from DB, generic Indian bank/UPI defaults; extracts
      amount, direction, account hint, counterparty/UPI id, UPI ref, available balance, timestamp.
- [ ] `SmsReceiver` (manifest, `SMS_RECEIVED`), sender → account resolution, ignore unlinked.
- [ ] `CatchUpScanner` reading the inbox from `lastScannedAt`; `SmsScanWorker` periodic;
      one-time 30-day backfill from onboarding.
- [ ] Dedupe: UPI ref identity, else account+amount+direction within ±5 min.
- [ ] Transfer pairing: opposite directions, equal amount, two own accounts, ±30 min → suggest MOVE,
      one `transferGroupId`.
- [ ] Needs review inbox: list raw unparsed financial SMS, parse-by-hand, create rule, dismiss.
- [ ] Categorize notification with two most-used category actions + "Other…"; quick categorize sheet.
- [ ] Test parser screen: paste SMS → extracted fields → save rule for sender.
- [ ] Onboarding: permission requests, blocked-state detection, restricted-settings explainer,
      first account + sender linking, optional backfill.
- [ ] Unit tests: parser per default pattern, dedupe windows, pairing windows, direction detection,
      amount edge cases (lakh grouping, decimals, `Rs.`/`INR`/`₹`).
- [ ] Build + tests green → commit.

## M3 — Accounts and reconcile
- [ ] `BalanceCalculator`: expected balance per account per the SPEC formulas, card = owed.
- [ ] Accounts screen: per account expected balance, type badge, opening info, edit/add, sender links.
- [ ] Nightly reconcile screen: type actual balance → expected vs actual vs difference → one-tap
      adjustment with note, or skip; writes `reconcile_log`.
- [ ] Unit tests: every balance formula, card charge vs card payment, adjustments, pass-through
      netting, opening-date cut-off.
- [ ] Build + tests green → commit.

## M4 — Plan, month view, home
- [ ] Plan settings screen: salary + day, day types and weekday map, fun per month, recurring bills
      (day-of-month or every-N-days, peak-month override), planned moves.
- [ ] `PlanCalculator`: daily plan to date, bills due to date, fun carry-over chain, totals, drift.
- [ ] Month view: per-group plan / actual / drift, fun available + left, pass-through separate line,
      month picker, to-date mode for the current month.
- [ ] Home dashboard: this month's drift by group, uncategorised count, each account's expected
      balance, days to next salary.
- [ ] Unit tests: daily plan across weekday maps and partial months, bills schedules incl.
      every-N-days and peak months, fun carry-over over three months with an overspend, drift signs.
- [ ] Build + tests green → commit.

## M5 — Backup
- [ ] JSON export of all tables with `schemaVersion` + CSV of transactions, written to a SAF
      tree the user picks (persisted permission).
- [ ] `BackupWorker` daily automatic export.
- [ ] Import/restore from JSON: version check, replace-all inside one transaction, summary of what
      was restored.
- [ ] Unit tests: round-trip export → import equality, version refusal, CSV escaping.
- [ ] Build + tests green → commit.

## Later (not tonight — mirrored in PROGRESS.md)
Notification listener for GPay/PhonePe/Slice payee names · loans · goals (EF trigger, EF target,
wants fund, net-worth target) · month-end values and net worth · monthly summary · CSV import of past
months from the sheet · release signing with one fixed keystore.
