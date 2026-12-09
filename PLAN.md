# PLAN

The end-to-end plan is `docs/APP_PLAN.md`; receipt OCR detail is `docs/RECEIPT_OCR_PLAN.md`.
This file tracks milestone tasks.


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

## M5 — Backup (finish)
- [x] JSON export of all tables with `schemaVersion` + CSV of transactions, written to a SAF
      tree the user picks (persisted permission).
- [x] `BackupWorker` daily automatic export.
- [x] Import/restore from JSON: version check, replace-all inside one transaction, summary of what
      was restored.
- [x] Fix `BackupService.snapshot()` to include archived accounts (`allAccounts()`), all
      categories (`allCategories()`), disabled bills/moves/rules; clean up `BackupWorker.doWork()`.
- [x] `BackupScreen.kt` wired into Settings and `MoneyRoot` (choose SAF folder, show folder & last
      backup time, Export now, Restore from JSON with confirmation dialog).
- [x] Unit tests (`BackupCodecTest.kt`): round-trip export → import equality, version refusal,
      CSV escaping, empty DB export.
- [x] Build + tests green → commit.

## M6 — Smarter capture: auto-move pairing & merchant auto-categorization
- [ ] Fix `SmsIngest.kt` transfer pairing: when a debit and credit of equal amount match across two
      own accounts within ±30 min, auto-convert into a single `MOVE` (`HUB_TO_SPEND` for Hub→Spend,
      `CARD_PAYMENT` for Hub→Card, else `OTHER_TRANSFER`) with `counterAccountId` and
      `needsCategory = false` (removing the duplicate leg so income/spending never double-count).
- [ ] Add `merchant_rules` Room table (migration 1 → 2), `MerchantRuleDao`, and pure `MerchantMatcher`
      (case-insensitive substring/prefix match on counterparty).
- [ ] Hook `MerchantMatcher` into `SmsIngest.kt` so known merchants auto-categorize silently.
- [ ] Add "Remember for this merchant" switch in `ManualEntryScreen` + `MerchantRulesScreen` under
      Settings to view/delete learned rules.
- [ ] Unit tests for auto-move conversion and merchant rule matching.
- [ ] Build + tests green → commit.

## M7 — Flexible salary window & event-driven (`ON_SALARY_DAY`) schedules
- [ ] Room schema update (migration 2 → 3):
      - `PlanSettingsEntity`: `salaryMode` (`FIXED` | `WINDOW`), `salaryWindowStart`,
        `salaryWindowEnd`, `salaryExpectedDay`.
      - `PlannedMoveEntity`: `anchor` (`FIXED_DAY` | `ON_SALARY_DAY` | `SALARY_PLUS_DAYS`),
        `offsetDays`, `useFullCardOwed`, `shiftSundayToMonday`.
      - `AccountEntity`: optional `creditLimitMinor` for Card limit warnings.
- [ ] `PlanCalculator` updates:
      - Detect actual `MONEY_IN / SALARY` arrival in the current month.
      - Payday status (`ARRIVED`, `IN_WINDOW`, `FIXED_COUNTDOWN`, `WINDOW_COUNTDOWN`).
      - Pre-salary Spend runway projection (conservative latest-window-day projection).
      - Salary Day Checklist (resolves `useFullCardOwed` dynamically and auto-checks completed moves).
- [ ] Update `PlanSettingsScreen` and `AccountsScreen` for fixed vs. window salary, `ON_SALARY_DAY`
      anchor, full card owed toggle, and optional credit limit.
- [ ] Unit tests for fixed vs. window countdowns, salary arrival detection, pre-salary runway
      projection, and Salary Day Checklist.
- [ ] Build + tests green → commit.

## M8 — Visual polish & smooth setup (fintech UI upgrade)
- [ ] `Theme.kt`: semantic `FinanceColors` (Emerald under-plan/inflow, Coral over-plan/alert, Amber
      window/review, crisp dark & light surface hierarchy) + tabular numerals (`tnum`).
- [ ] `HomeScreen.kt`: Monthly Pulse hero card with horizontal progress bars (`Daily`, `Fun`,
      `Bills`, `One-off`), smart alerts (pre-salary Spend gap, Card limit, uncategorized count),
      Salary Day Checklist card, payday window pill, swipeable account strip with card utilization
      meter, and `+` FAB.
- [ ] `MonthScreen.kt`: matching progress bars and semantic drift badges.
- [ ] `AccountsScreen.kt`: quick Indian bank/wallet preset chips (`SBI`, `HDFC`, `ICICI`, `Axis`,
      `Slice`, `Cash`) pre-filling common SMS sender IDs.
- [ ] Build + tests green + install on connected phone via `adb` → commit.

## Later
Notification listener for GPay/PhonePe/Slice payee names · loans · goals (EF trigger, EF target,
wants fund, net-worth target) · month-end values and net worth · monthly summary · CSV import of past
months from the sheet · release signing with one fixed keystore.

## M9 — Payment-app notification capture (done)
- [x] `NotificationSource`: `app:<package>` linking, exact package matching, app presets,
      notification title/text/bigText/subText flattening.
- [x] `SenderMatch` refuses `app:` entries so the two channels stay separate.
- [x] `SmsIngest.handleNotification()` sharing one `ingest()` with the SMS path; `TxSource.NOTIFICATION`.
- [x] `PaymentNotificationListener` with ongoing/group-summary filtering, `looksFinancial`
      pre-filter, two-minute repost suppression.
- [x] Notification-access status and grant button on the Capture & permissions screen.
- [x] Amount-only parser rule + weak `payment` direction marker, guarded against reminders.
- [x] Built-in parser rules synced by label on start.
- [ ] Prove on the device: grant access, make a ₹1 payment, confirm which channel fires.

## M10 — Share-sheet capture (done)
- [x] `SmsIngest.handleShared()` on the shared ingest path, `TxSource.SHARED`, no review filing.
- [x] `ShareCaptureActivity` with parsed preview, account chooser and three outcomes.
- [x] Manifest `SEND` (text/plain) and `PROCESS_TEXT` filters; "Add to Money" share label.
- [x] Parser: masked account hint fallback (`XXXX1234`, `**** 5678`).
- [x] `SmsReceiver` logs every arrival and outcome.
- [x] Verified on device, including dedupe of a re-shared receipt.

## M11 — Receipt screenshots (done)
- [x] Accept `image/*` shares; read the uri from stream extra, clip data or intent data.
- [x] `ReceiptOcr` on bundled ML Kit (offline model, no network).
- [x] `ReceiptText.flatten()` for OCR lines, with the parser respecting the separator.
- [x] Payee stop-list, reference matcher tolerant of the separator.
- [x] `tools:node="remove"` on INTERNET, verified with `aapt2 dump permissions`.
- [x] `abiFilters` arm64-v8a: 55 MB -> 27 MB.
- [x] Verified on device with a real screenshot share.

## M12 — Screen capture (in progress)
- [x] Strip SMS, notification and share capture; tag `sms-capture-v1` for restoring them.
- [x] `PaymentScreenReader` accessibility service, package-restricted to linked payment apps.
- [x] `ScreenGate`: only completed payments, never a typed/pending/failed amount.
- [x] `PaymentIngest.fromApp()` with dedupe, pairing, merchant rules, `TxSource.SCREEN`.
- [x] `Capture.manualMatch`: a captured payment merges into the user's own entry.
- [x] Account presets link apps as `app:<package>`; permissions screen rewritten.
- [ ] Turn the service on and capture a real payment end to end.
- [ ] Usage nudge + quick add, once screen capture is proven or ruled out.

## M13 — Usage nudge and quick add (built, not yet device-verified)
- [x] Remove the accessibility service; tag `screen-capture-v1`.
- [x] `NudgeRules` with visit length, already-recorded, quiet-period and staleness rules + tests.
- [x] `UsageWatcher` over UsageStatsManager; `UsageWatchWorker` every 15 minutes.
- [x] `QuickAddActivity`: amount, quick amounts, group, account, payee.
- [x] Duplicate guard: same account and amount within 90 minutes asks before saving.
- [x] Nudge notification, home-screen shortcut, usage-access permission screen.
- [ ] Grant usage access on the phone and confirm a nudge fires after a real payment.
- [ ] Decide whether to restore SMS capture if SBI's alerts come back.

## M14 — Template-aware receipt OCR (in progress)
Detailed design: `docs/RECEIPT_OCR_PLAN.md`.
- [x] Phase 1: restore share intake and on-device OCR.
- [x] Phase 2: `OcrSnapshot` with normalised boxes + JSON fixture dump.
- [x] Phase 3: `FieldRule` engine and template reader (pure, tested).
- [x] Phase 4: templates for GPay, Slice, PhonePe, Generic + **real** masked fixtures.
- [x] Phase 5: share screen names the matched template and every field is correctable.
- [x] Phase 6: dedupe wired through `saveReceipt`.
- [x] Fixtures for PhonePe and a Slice card spend; PhonePe prefers the UTR.
- [x] Ambiguous rupee sign surfaced as an alternative amount rather than guessed.
- [ ] Fixture for Paytm, and for a receipt where money was received.
- [ ] Confirm on the phone that re-sharing a receipt is refused as a duplicate.
