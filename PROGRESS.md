## Status at a glance

**Capture is a shared receipt, read by a per-app template.** Everything automatic was tried on the
real phone and ruled out: bank SMS (SBI silent since 23 Nov), app notifications (nothing posted),
and accessibility screen reading (UPI apps refuse to pay while it runs). Both are recoverable —
`git checkout sms-capture-v1 -- <path>` and `screen-capture-v1`.

### M14 — Template-aware receipt OCR (working on real receipts)

Design: `docs/RECEIPT_OCR_PLAN.md`. The recogniser returns a line per box with coordinates as
**fractions of the image**, so one template reads the same receipt at any size or crop. Rules are
spatial — "the amount is the tallest line in the top half", "the payee is the line below the To
label" — with the text rules as a fallback.

Verified against **four real receipts** shared from the phone:

| Receipt | Read as | Result |
| --- | --- | --- |
| Slice payment, ₹679 to a person | Slice | ₹679 · payee · ref · account 6320 |
| Google Pay, ₹170 to Zepto | Google Pay | ₹170 · Zepto · ref · account 4415 |
| PhonePe, ₹14,615 to a person | PhonePe | ₹14,615 · payee · **UTR** · account 4415 |
| Slice **card** spend, ₹40 at a tea shop | Slice | payee · ref · account 1234 · amount flagged (below) |

PhonePe's layout is unlike the others — the amount sits to the *right* of the payee row rather than
in a banner — and it prints two identifiers. The template prefers the **UTR**, because that is what
a bank quotes for the same payment, which makes dedupe work across sources.

### The rupee sign cannot be trusted

Across four receipts the recogniser read ₹ three different ways: as the letter **T** (`T679`), as
the digit **7** (`₹40` → `740`), and not at all (`₹170` → `170`). A leading letter is unambiguous
and is stripped. A leading **7** is not: `740` is either ₹740 or ₹40, and no amount of text
analysis can settle it.

So the app does not pretend. It fills in the literal reading and offers the other one as a chip —
*"or ₹40"* — with a line explaining why. One tap, and nothing is ever silently wrong.

**Four bugs that only real receipts could have found:**

1. **The rupee sign is not reliably recognised.** Slice's `₹679` came back as **`T679`** — the glyph
   read as a capital T — and Google Pay's `₹170` came back as plain `170` with no sign at all. A
   single leading letter in that position is now treated as a currency mark, while a leading digit
   stays part of the number.
2. **A bare twelve-digit reference read as an amount** of ₹634 crore. A number with no currency
   mark now only counts as money if it is grouped or short enough to be plausible, and all amounts
   are capped at one crore.
3. **`UPI transaction ID` identified nothing** — it is on every UPI receipt ever printed — so Slice
   receipts were being read through the Google Pay template.
4. **The payee's masked VPA was mistaken for the payer's account.** The account hint is now taken
   from under the `From` line first.

Fixtures are the real recognition output with names and references masked, in
`app/src/test/resources/receipts/`, so the engine is tested against what the recogniser really
produces rather than an invented receipt. A debug button on the share screen writes new ones.

108 unit tests, 0 failures.

**Left to do:** templates and fixtures for PhonePe, Paytm and a Slice *card* spend; dedupe of a
re-shared receipt confirmed on the device; and a decision on whether the share screen should also
be reachable from inside the app rather than only from another app's share sheet.

### M13 — Usage nudge and quick add

- `NudgeRules` (pure, tested): a visit to a payment app is worth asking about only if it lasted
  more than 8 seconds (its screens joined into one visit), it is not already in the ledger, and it
  is less than two hours old. Each visit is asked about once, two nudges are kept two minutes
  apart, and one held back is asked later rather than dropped. A nudge that fires when nothing was
  paid trains the user to dismiss it, so the rules are deliberately shy.
- **How soon it asks.** With fast nudges on, six seconds after the user has clearly gone (another
  app in front, or the screen off), and thirty when that is not certain: nothing else has opened,
  or they went straight to Money. The watcher looks every two seconds while a visit is under way,
  so a clear leave is asked about in roughly six to nine seconds. The first payment on a phone
  took 31: going home, Android logs the home screen opening 0.7 seconds before the payment app
  closes, and only something opened after the close counted as gone. It is now measured from the
  app's last screen opening. That fix is tested in code, not yet on the phone. With fast nudges
  off it is still minutes.
- **A nudge that came too soon is taken back.** Back in the app within the 15 seconds that make it
  one visit, the nudge goes away and the visit is asked about again at its real end, unless the
  payment is already logged by then. `AskedVisits` keeps which visits were asked about, start and
  end, so this survives a restart.
- `UsageWatcher` reads Android's usage statistics — which app, for how long, and nothing else.
  There is no amount and no payee to be had; that is the price of not using accessibility.
- `UsageWatchWorker` runs every 15 minutes, the shortest period WorkManager allows. A prompt ten
  minutes after paying is still useful; a service watching continuously would cost battery for
  nothing.
- `QuickAddActivity`: amount, one-tap ₹20/50/100/200/500, group chips, account chips, optional
  payee. Reached from the nudge, a home-screen shortcut and the dashboard.
- **Duplicate guard**: adding an amount that matches one already recorded on the same account
  within 90 minutes asks first, rather than silently counting the money twice.
- Permissions screen rewritten around usage access, and says plainly that the app cannot see the
  amount or the payee.

The accessibility service is deleted (tagged `screen-capture-v1`). It was a hazard left in place:
enabling it would have made payments start failing with no obvious cause.

96 unit tests, 0 failures.

**Not yet verified on the device:** usage access has not been granted and no nudge has fired. The
phone dropped off wireless debugging before that could be tested.

### M12 — AccessibilityService on the payment screen

- `PaymentScreenReader` receives events from the watched payment apps **only** — the package list
  lives in `res/xml/payment_screen_reader.xml`, so Android never delivers anything else to it.
- `ScreenGate` (pure, tested) is the safety catch: it requires wording that says the payment
  *happened* and vetoes anything that looks unfinished or failed. Without it the service would
  record the amount sitting on screen while it is being typed, confirmed, pending or declined —
  inventing money movements that never occurred.
- `ScreenText.flatten()` turns the node tree into one line the parser can read; the same screen is
  acted on once per three minutes however often its content changes.
- `PaymentIngest.fromApp()` replaces the SMS ingest: parse, dedupe, transfer pairing, merchant
  rules, then save with `TxSource.SCREEN`.
- **Duplicate protection for hand-typed entries** (the user's own concern): `Capture.manualMatch`
  merges a captured payment into a row the user typed within the last 90 minutes instead of adding
  a second one, filling in the reference and payee rather than duplicating the amount.
- Accounts link apps as `app:<package>`; presets now carry them (GPay and PhonePe on the SBI hub,
  since UPI pays out of the bank behind it; the Slice app on the Slice accounts).
- Permissions screen rewritten for the accessibility switch, including the sideload
  "Allow restricted settings" path, which blocks accessibility exactly as it blocked SMS.

The app now declares **no SMS permissions at all** — only POST_NOTIFICATIONS plus WorkManager's own.
93 unit tests, 0 failures. APK back to 13 MB from 27 MB once ML Kit went.

### A silent data-loss bug found while wiring this up

The account editor saved its capture sources from `rememberCoroutineScope()`, which Compose cancels
the moment the dialog leaves composition — which is immediately, because saving closes the dialog.
So sources were written sometimes, never, or half way. The SBI account created earlier had **no
sources at all** despite the preset filling them in, and nothing would ever have been captured for
it even with SMS working. Saving now happens in the ViewModel's scope.

Also fixed: `linkSender` upper-cased everything, which mangled `app:<package>` — package names are
case sensitive. And the editor now offers **app chips** (Slice, Google Pay, PhonePe, …) so nobody
has to type `app:com.google.android.apps.nbu.paisa.user` on a phone keyboard.

**Not yet proven:** the service has not captured a real payment. It is registered and Android lists
it, but the switch is off.


| Milestone | State |
| --- | --- |
| M0 scaffold, build, app shell | **done** — build green, 17 tests pass, running on the phone |
| M1 data layer, manual entry, list | **done** — exercised end to end on the phone |
| M2 SMS capture | **done** — parser, receiver, scan, dedupe, pairing, review inbox, notification |
| M3 accounts + reconcile | **done** — expected balances and nightly reconcile, checked on device |
| M4 plan + month + home | **done** — plan settings, month view with Fun carry-over, dashboard |
| M5 backup | **done** — `BackupScreen`, Settings/Nav wiring, full-table DAO queries, transactional restore, `BackupWorker` cleanup, and `BackupCodecTest` passing |
| M6 smarter capture | **done** — auto-move pairing in `SmsIngest`, `merchant_rules` table + Room migration 1→2, `MerchantMatcher`, "Remember for payee" switch, `MerchantRulesScreen`, and unit tests |
| M7 flexible salary & schedules | **done** — Fixed vs. Window salary (e.g. 13–20), `ON_SALARY_DAY` / `SALARY_PLUS_DAYS` moves, dynamic full-card bill, Spend runway projection, Salary Day Checklist, Room migration 2→3, and unit tests |
| M8 visual polish & setup | **done** — semantic `FinanceColors` (light + dark), `tnum` typography, Monthly Pulse hero card with progress bars, smart alerts, swipeable account strip with card limit meter, `+` FAB, and Indian bank preset chips |

## Environment as actually set up

- **Android SDK** was missing on this Mac. Command-line tools installed to `~/Library/Android/sdk`,
  licences accepted, `platform-tools` + `platforms;android-36` + `build-tools;36.1.0` installed.
  `local.properties` (git-ignored) holds `sdk.dir`; recreate it on another machine.
- JDK 21, Gradle 8.14 (wrapper), `adb` 37.0.0 from Homebrew.
- **Test device**: Nothing Phone (1), codename `Spacewar`, model A063, Android 15 / API 35.
  Debug APK installs and launches: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- Deliberately **not** on the newest toolchain: AGP 8.13.2 / Kotlin 2.2.21 / KSP 2.2.21-2.0.5 /
  Room 2.8.2 / Compose BOM 2026.01.00, `compileSdk` + `targetSdk` 36, `minSdk` 26. AGP 9.5 and
  Kotlin 2.5 exist but change the Gradle DSL; this set is the newest one whose pieces are known to
  fit together. Bumping it is a separate, testable change.

## Done — M0

- Gradle Kotlin DSL + version catalog, `:app` module, Compose M3, Room/KSP/WorkManager wired,
  manual-DI `AppContainer`, Material 3 theme with dynamic colour, five-tab shell
  (Home · Activity · Accounts · Month · Settings), adaptive launcher icon.
- Manifest declares **no INTERNET permission**; cloud backup and device transfer both opted out.
- `SPEC.md`, `PLAN.md`, `README.md`, this file.
- Verified on device: app launches, tabs switch, no crash in logcat.

### Two build problems already solved (don't re-introduce them)

1. **Room schema export raced itself.** With `ksp { arg("room.schemaLocation", ...) }` the debug and
   release KSP tasks wrote the same `schemas/1.json` in parallel and one read it half-written
   (`Expected end of the object '}'`). Fixed by applying the `androidx.room` Gradle plugin and
   `room { schemaDirectory(...) }`, which gives each variant its own directory.
2. **`Icons` went missing.** Dropping `material-icons-extended` to keep dependencies minimal also
   removed the core icon set, which Compose M3 no longer pulls in transitively. Fixed by adding
   `androidx.compose.material:material-icons-core` explicitly.

## Done — M1

- Room entities for every table the whole app will need (accounts, sms_senders, categories,
  transactions, plan_*, parser_rules, needs_review, reconcile_log, scan_state, kv), enum converters,
  six DAOs, `MoneyDatabase`, first-run seeder (category **groups** only, no amounts).
- `AccountRepository`, `CategoryRepository`, `TransactionRepository`; `AppContainer` now builds the
  database and repositories lazily and seeds on first run.
- `Money` (Long paise, Indian grouping, tolerant parser) and `MoneyClock` (`Asia/Kolkata`) —
  17 unit tests.
- Screens: transaction list (grouped by day, per-day spending total, uncategorised banner) and
  manual entry (kind · amount · account · group/category · move kind · income kind · pass-through
  direction · date · payee · note), plus edit and delete.
- **Accounts screen pulled forward from M3**: without it M1 could not be used at all, since manual
  entry needs an account to exist. It adds, edits and deletes accounts with type, last-4 hint,
  opening balance (opening *owed* for cards) and opening date. Balances and reconcile stay in M3.

Verified on the phone, not just compiled: created a Spend account with a ₹5,000 opening balance,
added a ₹250 Fun payment, and the list rendered `Today · spent ₹250` with the row
`21:36 · Fun · Spend · -₹250`.

### Test data on the device

That walkthrough left one account ("Spend") and one ₹250 transaction in the app on the phone.
Delete them from the app when you start entering real data — tap the row, then the bin.

## Done — M2

- **Parser** (`domain/sms/SmsParser.kt`, pure Kotlin): rules are regexes with named groups; only
  `amount` is required, and `dir`, `hint`, `party`, `ref`, `bal` are filled in by generic extractors
  when a rule omits them. Three built-in Indian bank/UPI patterns are seeded on first run and the
  user's own rules are tried first (lower priority number wins). A rule whose regex does not compile
  is skipped, never fatal.
- **Sender matching** (`SenderMatch`): `VM-HDFCBK`, `AD-HDFCBK-S` and `HDFCBK` all match one linked
  sender id; different banks never do.
- **Dedupe and pairing** (`domain/sms/Capture.kt`): UPI reference is identity when present — two
  different refs are two payments however close together. Without a ref, same account + amount +
  direction within ±5 min is the same payment. A debit and a credit of equal amount in two different
  own accounts within ±30 min pair into one transfer (closest in time wins, already-paired legs are
  left alone).
- **Receiver + catch-up scan**: manifest-registered `SMS_RECEIVED` receiver (multipart messages are
  joined before parsing) plus `SmsScanner`, which reads the inbox forward from the last scan on app
  start and from a 2-hourly `SmsScanWorker`. Onboarding offers a one-time 30-day backfill.
- **Never lost**: a financial-looking message no rule can read goes to the **Needs review** inbox
  with its raw text; the same message is never queued twice.
- **Ask me**: captured debits post a notification ("₹250 to RAJU TEA STALL — what was this?") with
  the two most-used categories as one-tap actions plus "Other…", which deep-links into the edit
  screen for that payment. Notifications are skipped silently when the user has not allowed them.
- **Screens**: Settings hub, Capture & permissions (status, request, restricted-settings explainer,
  scan now, backfill), Needs review, Test parser (paste an SMS, see every extracted field, save a
  rule for that sender, delete rules). Accounts gained a comma-separated SMS sender field.
- 43 unit tests covering parser shapes (UPI debit, salary credit, card spend, lakh grouping, refund,
  OTP, promo, balance-not-amount, custom and broken rules), dedupe and pairing windows, and sender
  matching.

Verified on the phone: permissions granted, built-in rules seeded, and the Test parser read a pasted
`Rs.250.00 debited ... to RAJU TEA STALL UPI Ref 412345678901` into
₹250 · DEBIT · hint 4521 · RAJU TEA STALL · ref 412345678901.

## Done — M3

- `BalanceCalculator` (pure Kotlin): one code path for every account type. A transaction is a debit
  of the account it names and a credit of the account it moves to; for a `CARD` the balance means
  **owed**, so a debit raises it and a credit lowers it. Adjustments carry their own sign.
  Transactions before an account's opening date are ignored.
- Accounts screen shows each account's expected balance (cards say "owed").
- Nightly reconcile: expected vs typed actual vs difference per account, one tap to accept the
  difference as a signed `ADJUSTMENT`, and every check appended to `reconcile_log` whether or not an
  adjustment was written. Nothing is written until the user accepts.
- 15 more unit tests: spending, moves, salary, card charge vs card bill (and the double-count trap),
  saving and loan payments leaving the hub, settled and unsettled pass-through, signed adjustments,
  the opening-date cut-off, cash, and a whole-portfolio pass.

Verified on the phone: ₹5,000 opening − ₹250 Fun = **₹4,750** expected; typing an actual of ₹4,700
showed a difference of **−₹50**, accepting it wrote the adjustment, the balance became ₹4,700, the
check was logged, and the day's total still read "spent ₹250" — an adjustment is not spending.

## Done — M4

- `PlanCalculator` (pure Kotlin): daily plan summed per weekday's day type through a given day;
  bills by day-of-month (clamped into short months) or every-N-days (the run keeps its phase across
  month boundaries) with peak-month overrides; the Fun chain, where what is left rolls forward and
  an overspend carries as a negative; drift as actual − plan, positive meaning over.
  One-off is planned at zero by definition, so every one-off rupee is drift. Uncategorised spending
  is left out of the groups rather than guessed at.
- **Plan settings**: net salary and salary day, fun per month, day types with their daily budgets,
  a weekday → day type map, recurring bills (schedule, peak amount and peak months, on/off) and
  planned moves (kind, amount, day of month, from/to accounts).
- **Month view**: plan / actual / drift per group with a total, "to date" versus whole month for the
  current month, month stepper, the Fun pot (carried in, this month, available, spent, left) and
  pass-through on its own line with what is still owed to you.
- **Home**: finish-setting-up card while accounts or plan are missing, uncategorised count, drift by
  group for the month to date, expected balance per account, and days to next salary.
- 16 more unit tests: daily plans across weekday maps and partial months, unmapped weekdays, bills
  on the 31st in February, every-N-days runs across months, peak months, disabled bills, the Fun
  chain with an overspend, drift signs, and a full month report that keeps moves, money in and
  pass-through out of the spending figures.

Verified on the phone: saved a plan (₹85,000 salary on day 1, ₹5,000 fun), and the Month view showed
Fun plan ₹5,000 against actual ₹250 with drift −₹4,750, while Home showed the same drift, the
₹4,700 balance and "25 days to salary".

## In progress — M5 (stopped mid-milestone: session usage limit)

Written and compiling, **not yet exercised or tested**:

- `BackupFile` — every table in one snapshot, with `schemaVersion`. All Room entities are now
  `@Serializable`, so there are no duplicate DTOs to keep in step.
- `BackupCodec` (pure) — pretty JSON encode, decode that **refuses a file from a newer schema**
  rather than half-reading it, and a transactions CSV with proper quoting/escaping.
- `BackupService` — picks up the SAF tree the user chose (persisted permission), writes
  `money-backup-<stamp>.json` and `money-transactions-<stamp>.csv`, and restores by clearing all
  tables and re-inserting. Nothing touches the network; the app still has no INTERNET permission.
- `BackupWorker` — daily export, no-op until a folder is chosen. Scheduled from `MoneyApp`.
- `androidx.documentfile` added to the version catalog for SAF writes.

**To finish M5, in this order:**

1. **Backup screen** (`ui/backup/BackupScreen.kt`) + a "Backup" row in Settings and a
   `settings/backup` route in `MoneyRoot`. It needs: choose folder
   (`ActivityResultContracts.OpenDocumentTree` → `BackupService.rememberFolder`), show the chosen
   folder and `lastBackupAt`, "Export now" (`export`), and "Restore from file"
   (`OpenDocument(["application/json"])`) behind a confirm dialog, since restore replaces
   everything.
2. **Tests** (`app/src/test/.../data/backup/BackupCodecTest.kt`): encode → decode round-trip
   equality; a file with `schemaVersion = 99` is refused; CSV escaping for a payee containing a
   comma, a quote and a newline; empty-database export.
3. **Two rough edges in `BackupService.snapshot()`**: it uses `db.accounts().activeNow()`, which
   **drops archived accounts** from the backup, and `db.categories().mostUsed(Int.MAX_VALUE)` as a
   "select all" — both want proper `allAccounts()` / `allCategories()` DAO queries before anyone
   relies on a restore.
4. `BackupWorker.doWork()` has a pointless `require(...)` in its success branch — delete it.

## Done — M9: payment-app notification capture

A second capture channel for payments that never produce a bank SMS. Both channels run the same
`SmsParser`, `Capture` dedupe, transfer pairing and `MerchantMatcher`, so one payment seen twice
stays one transaction.

- `NotificationSource` (pure): an app is linked to an account as `app:<package>`. Matching is
  **exact** (no fuzzy package matching), and `SenderMatch` now refuses `app:` entries outright, so
  the SMS sender `SLICE` and the Slice app can never read each other's traffic. Presets for Slice,
  GPay, PhonePe, Paytm, CRED, BHIM and Uni, plus `bodyFrom()` which flattens a notification's
  title / text / bigText / subText into one deduplicated line.
- `SmsIngest` refactored: `handle()` (SMS) and `handleNotification()` (push) both feed one private
  `ingest()`; rows record `TxSource.NOTIFICATION` and carry `app:<package>` in `smsSender`.
- `PaymentNotificationListener` (`NotificationListenerService`): skips ongoing bars and group
  summaries, pre-filters with `looksFinancial` before touching the database, suppresses an
  identical repost from the same app inside two minutes, and reuses the "what was this?"
  notification unless a merchant rule already classified it.
- Capture & permissions screen gained notification-access status and a button into the system
  settings, with plain wording about what the permission does and that nothing leaves the phone.

**Two parser fixes that help SMS as much as notifications:**
- `Payment of Rs.250 was successful` now reads as a debit. It carries no verb the parser knew, so
  a lowest-priority amount-only rule was added and direction falls back to a weak `payment` marker.
- That marker is ignored when the text is about money that has not moved: `payment of Rs.5,000 is
  due on 5th` and `autopay ... is scheduled` are no longer captured. A real `debited` still wins
  over the guard.
- Built-in parser rules are now **synced by label** on every start instead of seeded only into an
  empty table, so existing installs pick up new built-ins.

103 unit tests, 0 failures.

### The Slice package was wrong, and the phone settled it

The first guess, `in.slice.android`, is not what Slice ships as — the installed package on the
device is **`indwin.c3.shareapp`** (v19.14.0), from its SlicePay/Indwin origins. Its notification
channel `gipl` is named **"transactional"** at `IMPORTANCE_HIGH`, which is good evidence Slice does
post spend alerts. The `Slice` and `Slice Card` account presets now link
`SLICE, SLICES, app:indwin.c3.shareapp`.

### What the phone's own inbox says (measured 2026-12-07)

Sender ids were read off the device (addresses and counts only, never message text):

| Sender core | Messages on the phone | Most recent |
| --- | --- | --- |
| `SLCBNK` (Slice, 7 operator prefixes) | 233 | 2026-12-06 00:29 |
| `SBIUPI` | 903 | 2026-11-23 02:13 |
| `HDFCBN` | 302 | 2026-10-06 11:35 |
| `GROWWO` | 15 | 2026-12-05 10:38 |

**Slice texts as `SLCBNK`, not `SLICE`, and HDFC as `HDFCBN`, not `HDFCBK`.** The shipped presets
would never have matched either, so no Slice SMS would have been captured at all. Both are fixed.
SBI's `SBIUPI` was already right.

The headline: **SMS is the live channel** — Slice texted as recently as yesterday and SBI has 903
messages on this phone. Any future work should assume SMS first and treat notifications as the
supplement.

### Not yet proven on the device

The listener has **not** run on the phone yet. `adb install` is blocked by
`INSTALL_FAILED_UPDATE_INCOMPATIBLE` — the installed copy was signed with a different debug key, so
updating needs an uninstall, which wipes the database. Correct order: **export a backup from
Settings → Backup first**, then uninstall, install, restore from the JSON. This is exactly what the
fixed release keystore on the backlog is meant to prevent.

**First live test, 2026-12-07 ~23:50 — inconclusive, and that is itself a finding.** Notification
access was granted via `adb` and the listener confirmed bound (`ServiceRecord … c:android`), with a
diagnostic logging every post from Slice, GPay, PhonePe, Paytm and SBI regardless of content. A
payment was made. Result: **no notification, no SMS and no log line**, and no bank SMS of any kind
arrived on the phone that whole day, although Slice had texted the day before.

So the test did not show "notifications do not work" — it showed that this particular payment
produced nothing on any channel. Before drawing conclusions, the next session must establish which
app and which funding account were used, and repeat with a payment known to debit SBI or Slice.

## Done — M10: share-sheet capture

The capture channel that needs **no permission at all**. The app registers as a share target for
plain text (and as a PROCESS_TEXT handler), so a receipt shared from Slice, GPay or PhonePe is read
by the same parser, dedupe, pairing and merchant rules as a bank SMS.

- `SmsIngest.handleShared(text, at, accountId)`: no sender to match, so the user picks the account;
  everything else is the shared `ingest()` path with `TxSource.SHARED`. Unreadable shares are
  reported to the user rather than filed in the review inbox, since they are standing right there.
- `ShareCaptureActivity`: shows what was parsed (amount, direction, payee, reference), an account
  chooser defaulting to the first SPEND account, then Add payment. Three outcomes — captured
  (with a "Categorise now" jump into the edit screen), already captured, or no amount found.
- Parser gained a **masked account fallback**: receipts print `SBI XXXX1234` or `**** 5678` with no
  a/c keyword, which the old hint pattern could not see.
- `SmsReceiver` now logs every arriving message and the outcome, so an SMS ignored for want of a
  linked account can no longer look identical to no SMS arriving.

111 unit tests, 0 failures.

Verified end to end on the phone: created an SBI Hub account from the corrected preset (senders
`SBIINB, SBIPSG, SBIUPI` filled automatically), shared a GPay-style receipt
(`Rs.100 Paid to Rahul Sharma UPI transaction ID 412345678901`) which parsed to
₹100 · DEBIT · Rahul Sharma · ref 412345678901 and captured; **sharing the identical receipt again
reported "Already captured … Nothing was added twice"**; and the Accounts screen showed SBI at
−₹100. Cross-channel dedupe therefore works against a real database, not just in tests.

## Done — M11: shared receipt screenshots, read on the device

Sharing a receipt as *text* only works where an app offers it; GPay shares receipts as an **image**,
which is why Money was missing from the share sheet (`cmd package query-activities` confirmed: we
resolved for `text/plain`, zero handlers for `image/png`). So the share target now accepts
`image/*` and reads the picture.

- `ReceiptOcr` wraps ML Kit's **bundled** Latin text recogniser — the model ships inside the APK and
  runs entirely on the device.
- `ReceiptText.flatten()` (pure) joins the recognised lines with ` · `, dropping blanks, repeats and
  button labels. The parser treats that separator as a boundary, so a payee cannot swallow the
  words after it.
- Parser adjustments for receipt text: the payee matcher stops at the separator and at receipt
  wording (`completed`, `successful`, …), the reference matcher tolerates the separator, and a
  stop-list keeps furniture like "from receipt" or "from your account" from becoming the payee.
- `ShareCaptureActivity` reads the image from the stream extra, the clip data **or** the intent data
  — read permission rides on the latter two, so taking only the extra fails on some senders.

**The INTERNET guarantee was verified, not assumed.** A `tools:node="remove"` directive strips the
permission if any library merges it, and `aapt2 dump permissions` on the built APK confirms the app
ships with `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`, `READ_SMS`,
`RECEIVE_BOOT_COMPLETED`, `RECEIVE_SMS`, `WAKE_LOCK` — and **no INTERNET**.

APK went 14 MB → 55 MB with the bundled model, then back to **27 MB** by limiting native code to
`arm64-v8a`; every phone this is sideloaded onto is arm64.

Verified on the device: a receipt screenshot shared into the app was read on-device and parsed to
₹237 · DEBIT · reference 998877665544.

### What the first real receipts taught us (2026-12-08)

Sharing worked from both Slice and GPay — the app opened and read both screenshots — but neither
captured, for two different reasons, both now addressed:

- **Slice** printed `Self transfer of 100 · To SBI · …` with **no rupee symbol**, and every rule
  required a currency marker. Added a last-resort rule that reads an amount after `of`, `for` or
  `amount`, with an anchor word required so a reference number or date can never be mistaken for
  one, and `transfer`/`transferred` joined the debit words. Verified on the device: that receipt
  now reads ₹100 · DEBIT.
- **GPay** gave `UPI transaction ID · … · To: Example Payee · Completed · …` with **no amount
  anywhere in the text** — that screenshot was the details pane, and GPay's large ₹ figure sits
  above it. Nothing to fix in code; the screenshot has to include the amount.

Also from the same test: `SEND_MULTIPLE` was not declared (apps that share "one or more" items use
it), `application/pdf` is now accepted and rasterised with `PdfRenderer` before recognition, and
the share row is labelled **Money** rather than "Add to Money" so it is findable by name.

### Test data left on the phone

An `SBI · Hub` account with a ₹0 opening balance (worth keeping — set its real opening balance) and
one ₹100 "Rahul Sharma" transaction from the share test (delete it: Activity → tap the row → bin).

## Next

1. **Why has SBI gone quiet?** Two live tests captured nothing because **no bank SMS arrived at
   all**: a ₹1 GPay UPI payment and a ₹100 Slice-savings → SBI self transfer both produced no SMS
   and no notification, 40 minutes apart. The phone receives bank SMS fine (Slice texted on 6 Dec)
   and `InboundSmsHandler` confirmed nothing inbound. SBI's last message was **23 Nov**, which
   suggests its transaction alerts lapsed rather than the app being at fault. Check SBI's SMS alert
   registration in YONO or net banking; if alerts resume, the SMS channel already built covers most
   spending. Diagnostics are now in place on both channels so the next real message will say
   exactly what happened.
2. **Real SMS parser tuning** from masked SBI and Slice samples. `samples/sms_samples.txt` still
   does not exist; until it does the parser runs on four generic patterns.
3. **Guided 3-step onboarding wizard**, bottom-sheet quick categorizer, pass-through split helper.
4. **Loans, goals, month-end net worth, monthly summary** (brother loan schedule, EF Rule 6/8,
   wants fund, Groww/EPF/MOD month-end values). Needs a Room v4 migration.
5. **Fixed release signing keystore** so updates install over the old app on all three phones —
   newly urgent, since the signature mismatch above is the second time this has cost a reinstall.
6. If neither SMS nor notifications cover a payment app, the only remaining options are an
   accessibility service reading the payment success screen (invasive, brittle) or a usage-stats
   nudge that prompts for manual entry. Decide only with the evidence from step 1.

## Known issues / watch-outs

- Driving the UI over `adb input tap` is misleading while the soft keyboard is open: taps below the
  keyboard line hit the IME, not the app, so a Save button can look dead when it is fine. Dismiss the
  keyboard before tapping anything in the lower half.
- `adb exec-out screencap` on Nothing OS returns a frame with a ghost copy of the navigation bar
  near the top. The uiautomator hierarchy shows one nav bar only — it is a screenshot artifact,
  not a layout bug. Don't chase it.
- Transfer pairing uses a `transferGroupId` column rather than a `transfer_groups` table; one column
  is enough until pairing needs its own metadata.
- Launcher icon is a crude vector rupee mark — fine for sideloading, replace when convenient.
- `samples/sms_samples.txt` is absent, so parser rules will start from generic Indian bank/UPI
  patterns. Dropping a masked sample file in `samples/` and re-running M2's tests sharpens them.
- Android 13+ blocks SMS permissions for sideloaded apps until the user taps
  App info → ⋮ → **Allow restricted settings**. Onboarding must say so (M2).

## Later (explicitly not tonight)

Notification listener for GPay/PhonePe/Slice payee names · loans (schedule, repaid-to-date counting
only past-dated payments, clears-by date) · goals (EF trigger, EF target = 6 × monthly essentials,
wants fund, net-worth target) · month-end values (FD/MOD, investments, EPF) and
`net worth = spend + hub + FD/MOD + wants + investments + EPF − card owed − loans` (EF is already
inside hub + FD/MOD — never double count) · monthly summary rows · CSV import of past months from
the sheet · release signing with one fixed keystore so all three phones update in place.

---

## 10 December 2026 — the design is done end to end, and the stack is decided

### What changed in the product

The product was re-scoped to an MVP and then designed through to the end before any
more code. `docs/MVP_PLAN.md` is the spec; `docs/DESIGN_LANGUAGE.md` holds the tokens.

- **Manual entry is the MVP.** Shared-receipt OCR is parked — the parser, the templates
  and their tests all stay in the repo, with no UI entry point. Nothing in the MVP
  depends on them.
- **The nudge fires at four minutes**, not fifteen. Fifteen was a `WorkManager` limit,
  not a choice. The MVP polls `UsageStatsManager` with `AlarmManager.setAndAllowWhileIdle`
  on a five-minute window, only while the device is awake: four to six minutes typical,
  no foreground service.
- **A new end-of-day prompt at 21:30** for money received, because nobody logs income in
  the moment. It lists whoever owes you, so it is two taps.
- **Onboarding is six screens, one question each**: sign in, accounts, hub and spend
  roles, a credit card, opening balances, ready. The plan is deliberately *not* in
  onboarding — it is offered on the last screen as "now, or later".
- **Trackers are one section**, reached from Accounts rather than the tab bar: loan
  repayment, the monthly card bill, SIP planned against actual, EPF, plus net worth and
  lending which already existed.
- **Goals use concentric rings**, one per goal, outermost being the one that matters.

### The permission change — read this before building

The app now declares `INTERNET`, for Google sign-in and nothing else. That reverses the
original "no network permission at all" constraint, which had been verified in the built
APK with `aapt2 dump permissions`. The user chose this for the profile name and picture.

The claim on the first-run screen and in Settings is now the narrower, true one: signing
in is the only thing that ever leaves the phone; there is no server, no sync and no
analytics. That is no longer provable from the manifest, so a release check should assert
that no HTTP client, analytics SDK or backend is in the dependency list.

### The stack, closed

Native Kotlin with Jetpack Compose, and nothing else — reasons in `docs/MVP_PLAN.md`.
Material 3 stays a dependency but not a look: the theme is ours. Charts are hand-drawn in
Compose `Canvas`. Navigation Compose with type-safe routes. DataStore replaces the
leftover `SharedPreferences`. Credential Manager + Google ID for sign-in — not the
deprecated `GoogleSignInClient`.

### The canvas

28 artboards, all in the gold-on-black hairline language, at
`https://claude.ai/artifact/HGU2f7Wotkqh9c2hxneNMs`:

- Foundations (the design system, drawn with the real parts)
- Daily loop: Home, Activity, Quick add, The nudge, End of the day, Month
- Ledger: Accounts, Monthly reconcile, Net worth, Lending
- Trackers: Trackers, Loan repayment, Card bill, SIP, EPF, Goals
- First run: six numbered screens
- Setup and review: The plan, Every month, Settings, Shared receipt (parked)
- Flows: the three ways in, what is parked and why, the morph frames, the month cycle

Checked: tags balanced, all internal links resolve, every frame matches the index, ring
arcs match their circumferences, both fonts declared on all 28, no leftovers from the
earlier skin.

### Resume point

Design is finished. The next code is **Phase A** from `docs/MVP_PLAN.md`: the six
onboarding screens, quick add, the four-minute nudge, the end-of-day prompt, Home and
Activity — built against `MoneyTheme` tokens, with the two fonts bundled as resources.
The first job in the repo is the theme itself (colour, type, the hairline and track
primitives, the three chart composables), because every screen depends on it.

---

## 10 December 2026 — Phase A, part one: the design system and the setup flow

### What is in the app now

**`ui/design/` — the design system, drawn rather than themed.**

- `Tokens.kt` — the nine colours and the measurements, with `isSpendable` / `isParked` /
  `isOwed` living in the domain so the maths and the UI cannot disagree.
- `Type.kt` — Instrument Sans (variable, one file covers 400/500/600) and Instrument Serif,
  both bundled from Google Fonts under the OFL, licences in `assets/licences/`.
- `Primitives.kt` — `MoneyScreen`, `Rule`, `Caption`, `StepBar`, `Track`, `LedgerRow`,
  `FieldRow`, `PickRow`, `MoneySwitch`, `PrimaryButton`, `OutlineButton`, `QuietButton`,
  `TextTabs`, `SerifInput`, `TopWash`.
- `Charts.kt` — `PlanCurve`, `DayBars`, `ConcentricRings`, `StreakBar`, all Compose `Canvas`.
  They take fractions, never rupees, so a chart cannot disagree with the figure above it.

`ui/theme/Theme.kt` is now dark only and feeds Material 3 from these tokens. `FinanceColors`
stays as a shim so the screens written before the redesign still compile and no longer render
in Roboto.

**`ui/onboarding/` — six screens, one question each.** Sign in, accounts, hub and spend roles,
a credit card, opening balances, ready. Nothing is written until the last button, so leaving
half way leaves no half-built ledger. `MoneyRoot` gates on `StateKeys.SETUP_DONE`.

**`auth/SignIn.kt`** — Credential Manager with Google ID behind a small interface, and typing
your name as a first-class fallback rather than an error state.

### Three things worth knowing

1. **`AccountType.DEPOSIT` is new.** The design has FDs and sweeps — money you own that you
   cannot spend — and the model had nowhere to put them. A move *into* a deposit is now
   `MoveKind.SAVED` rather than a nameless transfer. No migration: the converter stores enum
   names, and nothing matched on the type exhaustively except two label functions.

2. **`INTERNET` is declared, and `ACCESS_NETWORK_STATE` came with Play Services auth.** That
   is the whole cost of Google sign-in. `aapt2 dump permissions` on the debug APK now reads:
   INTERNET, POST_NOTIFICATIONS, PACKAGE_USAGE_STATS, plus WorkManager's WAKE_LOCK,
   RECEIVE_BOOT_COMPLETED and FOREGROUND_SERVICE.

3. **The OAuth client id is not in the repo.** Put `googleWebClientId=…` in `local.properties`
   and it flows into `BuildConfig.GOOGLE_WEB_CLIENT_ID`. Without it the app still builds and
   runs: the Google button says so plainly and the name field is the path.

### Verified on the phone, not just in a test

Installed over the existing build (data preserved; the container backfills `SETUP_DONE` for
any install that already has accounts, so a working ledger is never walked through setup).
Setup itself can be opened on a debug build without wiping anything:

    adb shell am start -n com.moneytracker/.ui.MainActivity --ez preview_setup true

Two real bugs came out of looking at it on glass:

- `SerifInput` was only as wide as its own text, so the name field was almost unhittable.
  It now takes a `fill` flag, on for every field a thumb has to find.
- `TextTabs` drew its underline *below* its own node, so the gold line landed on the helper
  text underneath. It now sits on the node's bottom edge.

129 unit tests, no failures. `AccountTypeTest` pins the three buckets every screen asks a type
about; `SetupStateTest` pins the hub mapping and what the ledger starts from.

### Resume point

Next in Phase A: Home and Activity rebuilt on `ui/design`, then quick add, then the
four-minute nudge (`AlarmManager`, replacing the fifteen-minute `UsageWatchWorker` period) and
the end-of-day prompt. The charts are written and unused until Home lands.

---

## 10 December 2026 — Phase A, part two: Home and Activity

### The screens

**Home** is the pulse: the month's figure in the serif, your cumulative line against a dashed
plan line, where it went, and what happened today. `PlanCurve` is the first of the four charts
to be used in anger. Tabs are "To date" and "Whole month" — the artboard's third tab, Year,
waits for the Summary screen, because faking it would mean inventing twelve months of figures.

**Activity** is the ledger grouped by day, each day headed with what it cost. Search and the
four filters (All, Needs a category, Moves, In) both work, in memory, over the loaded rows.
`TransactionListScreen` is gone; `ActivityScreen` replaces it.

**The tab bar** is now ours: no border, no fill, the page fading out underneath it, and a flat
gold circle in the middle rather than a raised FAB. Icons are drawn in `Canvas` so their weight
matches the hairlines around them. Settings has left the bar — it is reached from the button at
the top right of Home, where you already are.

### A lie the old Home was telling

`PlanCalculator.report` built `total.actual` by adding up the four groups. Spending the app had
captured but could not attribute belongs to no group, so it was counted nowhere: Home said
**₹0 spent this month** while the SBI balance said **−₹101**. A test asserted this, under the
name "uncategorised spending is left out of the groups rather than guessed" — the name is right
about the groups and the assertion went further than the name, all the way to leaving the money
out of the ledger's headline.

`MonthReport` now carries `uncategorisedMinor`, `total.actual` includes it, and the groups still
guess at nothing. The groups therefore do not add up to the total while anything is
unattributed, which is the point: the gold row underneath says exactly how much and asks for a
tap. `UncategorisedSpendTest` pins all of it, and the old test now asserts the sharper rule.

`PlanCalculator.spendCurve` is new, with `SpendCurveTest`: cumulative spending per elapsed day
as a share of the whole month's plan, so the chart cannot disagree with the figure above it.

### Verified on the phone

Home reads ₹101 with "₹101 counted, but not yet attributed"; Activity shows both captures under
"Tuesday, 8 December" with the day total −₹101, gold dots, and "needs a category · SBI · 00:53".

141 unit tests, no failures.

### Resume point

Still in Phase A: quick add on the design system, the four-minute nudge (`AlarmManager`,
replacing the fifteen-minute `UsageWatchWorker` period) and the end-of-day prompt. Month,
Accounts, Reconcile and Settings are still on the old Material layout — they work, they just
have not been rebuilt yet.

---

## 10 December 2026 — Phase A, part three: quick add, the four-minute nudge, the daily ask

### Quick add

Rebuilt on the design system and, more to the point, **keyboard-free**: a serif amount with a
gold caret, the account and day as one tappable line that cycles, five one-tap amounts, the
group as text tabs, and a keypad whose keys have no boxes — the digits are the buttons. The
slack on a tall phone goes above the keys, never below them.

"Again" offers the payees you actually use: the three most frequent counterparties of the last
sixty days, each with the amount you usually pay them, read from the ledger rather than a list
anyone has to maintain. Tapping one fills both the payee and the amount.

The accounts are ordered by the answer to the setup question "which do you spend from" —
`StateKeys.QUICK_ADD_ACCOUNTS` — so the first tap is usually the right account.

The ninety-minute duplicate guard survives, now shown inline rather than in a dialog: *"There
is already ₹100 on SBI at 00:07. Same payment?"* with "Add it anyway" and "No, that is the
same one".

The `+` in the tab bar now opens quick add. `ENTRY_ROUTE` and `ManualEntryScreen` stay for
editing an existing row, which still wants a full form.

### The nudge, at four minutes

Four minutes is now a **rule** rather than a side effect of the scheduler:
`NudgeRules.SETTLE_MS`. A visit that ended less than four minutes ago is not asked about
however often the check runs — asking while you are still at the counter trains you to swipe
it away.

`NudgeCheck` holds the check. Two things call it:

- `NudgeAlarm` — an **inexact** `AlarmManager` alarm every four minutes that re-books itself
  each time it fires, and again after a reboot. Inexact on purpose: an exact alarm needs
  `SCHEDULE_EXACT_ALARM`, a permission meant for calendars, and would wake a sleeping phone to
  ask about a payment.
- `UsageWatchWorker` — the old fifteen-minute worker, kept as the net for when the phone was
  asleep and the alarm was deferred.

Two things the check learned: it honours `StateKeys.NUDGE_AFTER_PAYMENT`, the switch from the
last setup screen, which nothing read before; and the "last checked" watermark no longer moves
past a visit still inside its settle window, so a payment cannot slip through the gap between
two checks.

Verified on the phone: `dumpsys alarm` shows `com.moneytracker.CHECK_FOR_PAYMENTS`, type RTC,
next fire four minutes out, window +3m — exactly the inexact behaviour intended.

### The end of the day

`EndOfDayWorker` asks once a day at 21:30 Asia/Kolkata: *"Anything come in today?"* — opening
quick add in money-in mode. It honours `StateKeys.NUDGE_END_OF_DAY`.
`EndOfDayTimingTest` pins the first delay, because it is scheduled once and then repeats: if
it is wrong it is wrong every day after.

The richer end-of-day screen on the canvas — the list of who owes you, the day's summary —
waits for lending to exist. The notification and the money-in path are the useful half.

149 unit tests, no failures.

### Resume point

Phase A is done bar the screen that has no data behind it yet. Phase B next: Month, Accounts
and Reconcile rebuilt on the design system, then the plan screen. The quick-add save path is
exercised by hand but has no test around it, because the save lives in the composable — worth
lifting into a view model when Month lands.

---

## 10 December 2026 — Phase B: Month, Accounts, Reconcile and the plan

### The screens

**Month.** The month stepper as text, "To date / Whole month" when it is the current month, the
figure, how far over or under, and what is left per remaining day. `DayBars` is now in use: one
thin bar per day of the month, days still to come left faint, with the month's average day as a
dashed line. Groups carry a "% vs last month" where last month had something to compare with,
and uncategorised spending gets its own line rather than hiding. Then the fun pot with its
carry-in, and what you paid for other people.

**Accounts.** Spendable first, then what you owe with the card's limit as a 2dp meter, then what
is parked. Each row opens the editor. The reconcile prompt is a gold-dotted row at the bottom.

**Reconcile.** One account per screen, as designed: progress hairlines, what the app thinks,
what the bank says in the serif, the difference, and what an adjustment means. Cards are asked
about in their own words ("what the card says you owe"). It ends on a plain "that is all of
them" rather than dropping you back mid-list.

**The plan.** The biggest form in the app, rebuilt as a statement of how your month works:
what it plans to spend, the month's salary rhythm, what each kind of day costs, the week as
seven marks you tap to change, the fun pot, bills, and the moves you always make. Everything
saves as you type — there is no Save button to forget.

### Two pieces of domain work

`PlanCalculator.dailySpend` returns what each day of a month cost, one entry per day, with
`DailySpendTest` pinning it — including that the bars add up to exactly what the report calls
the month's total, and that uncategorised spending is in them because the money still left.

`MonthViewModel` now also builds last month's report (for the comparisons) and the whole
month's plan, so "a day left" and the dashed line are both about the month rather than the part
of it that has happened.

### What still wears Material

The three plan dialogs (day type, bill, planned move) and the account editor were extracted to
`PlanDialogs.kt` and `AccountEditorDialog.kt` and left as they are. They are the deepest forms
in the app and rebuilding them properly is its own piece of work. Everything around them is on
the design system.

### Verified

156 unit tests, no failures, and all four were then checked on the phone once it was charging.
Month, Accounts, Reconcile and the plan all render as designed against the real ledger.

One thing only glass could show: `DayBars` drew a minimum stub for *every* day, so a month with
one payment in it read as a dotted rule rather than as data. A day you have lived through and
spent nothing on now draws nothing; days still to come keep their faint stub, so the shape of
the rest of the month is still there.

### Resume point

Look at Month, Accounts, Reconcile and the plan on a charged phone before trusting them.
After that: the trackers section (loan, card bill, SIP, EPF), which is Phase C, and Settings,
which is the last screen still on the old layout.

---

## 10 December 2026 — Phase C, part one: the maths, the tables, the card bill

### Two calculators, written before any screen could show them off

`LoanCalculator` — ordinary amortisation: the EMI a bank would quote, what is owed after n
payments, how that splits into principal and interest both ways, and what paying extra would
save. Money is `Long` paise at every boundary; doubles only on the inside, rounded once on the
way out. A payment too small to cover the interest returns null rather than a number.

Writing its tests caught a real defect: `ceil()` on the month count invented a phantom month,
because the formula lands on 29.0000015 once the EMI and the balance have each been rounded to
paise. There is now an epsilon of a thousandth of a month — thirty times smaller than any
part-month a borrower would recognise, far larger than the rounding noise.

`CardCycle` — a card's month is not the calendar's. Statement day and due day are different
dates, so "what I spent this month" and "what this month's bill is" are different figures.
Days clamp to the length of their month: a card cut on the 31st is cut on the 28th in February.

### Four new tables

`loans`, `sips`, `holdings` and `goals`, at schema version 4. Four new tables and not one change
to an existing one, so nothing already in the ledger can be disturbed.

The migration SQL was checked column by column against the schema Room exports and will validate
against, then run against the real database on the phone: no crash, ledger intact. Worth noting
the build has no `fallbackToDestructiveMigration`, so a wrong migration crashes rather than
quietly wiping anything.

### The card bill

The first tracker, and the one with a deadline. It answers what the next bill will be and
whether the money for it is there — asked before the bill arrives, which is the only time the
answer is any use. The statement period is drawn as one line with the cut marked on it, the
statement and due days are set with steppers on the screen itself, and the last six bills are
summed over their own windows rather than over calendar months. Reached from the card on
Accounts.

179 unit tests, no failures.

### Not done yet in Phase C

The loan, SIP, EPF and goals screens, and the trackers index that ties them together. The
tables and the arithmetic they need are in; what is missing is the screens and the small
editors to create a loan or a SIP in the first place.

The card bill screen itself has only been seen in its empty state — there is no credit card in
the ledger on this phone, and inventing one to take a screenshot would have put a fake account
in a real ledger.

---

## 10 December 2026 — the billing cycle was a day out at both ends

A screenshot of the Slice app settled it. For a card with a statement day of the 13th, Slice
shows the period as **13 Nov – 12 Dec** and the statement as "available on 13 Dec".

`CardCycle` had the period running *to* the 13th and starting on the 14th. The statement day is
the day the bill is **generated**; the period it covers ends the day before. A day out at both
ends puts a payment on the wrong bill roughly one day in thirty — and it would have been
invisible until a bill arrived that did not match.

`BillingCycle` now carries `start`, `end` and `statementOn` separately rather than conflating
the last covered day with the day the bill is cut. The tests are pinned against what the card's
own app displays.

### Still open, from reading the sheet

- **Two numbers are called "limit".** The real credit limit on the Slice card is ₹1,50,000; the
  sheet's "Card limit (red at or above) ₹3,500" is an alert threshold, and the app's
  `creditLimitMinor` was built as the latter. The card bill screen uses it as the former, so with
  ₹3,500 in the field and ₹17,500 owed it would report 500% used. Both numbers need to exist.
- **"Is the money there?" is the wrong test for this user.** The card is paid when salary lands,
  not out of today's balance. Cash on hand can be a few hundred rupees in each account; the useful
  question is whether the salary will cover the bill, not whether the current balance does.
- **The salary window is unsettled**: the sheet says "lands between the 10th and 20th, planned on
  the 17th" and November's did land on the 17th; the user said "any day between the 1st and 20th".

### The sheet is already behind

On 10 December the sheet said the card owed one figure and the card itself said a larger one, a
gap of about ₹1,200. That gap is a day or two of unentered spending, which is the entire reason
this app exists.

---

## 10 December 2026 — a line you draw yourself, and the sheet's numbers in the app

### The alert is now a feature, not a mislabelled column

The old `creditLimitMinor` was never a credit limit: its own editor called it "Alert limit" and
suggested ₹3,500. That is a rule somebody set for themselves. Reading it as a credit limit — as
the card bill screen did — turned "warn me past ₹3,500" into "your limit is ₹3,500", and a card
owing ₹17,500 would have been reported at **500% of its limit**.

Accounts now carry `alertAtMinor` and `alertWhenAbove`: a line you draw yourself, in either
direction. On a card it means "tell me once I owe more than this"; on an account you spend from,
"tell me once it drops below this". `creditLimitMinor` is free to mean what its name says.
Schema 5 moves the old values across rather than letting them change meaning in place.

`AccountAlert` is five lines and pure, with tests. Nothing derives it, so nothing can argue with
it — the app's one job is to honour the number exactly. Home shows any account that has crossed
its line, not just cards.

### Backups carry the trackers

`BackupFile` gained loans, sips, holdings and goals; schema version 2. A restore before this
would have silently dropped a loan.

### The sheet is in the app

A one-off import script — kept out of this repository, since it carries real figures — builds a
restore file from the spreadsheet: four accounts with their 9 December balances, the whole plan, a
personal loan, EPF, and two goals. Loaded through the app's own restore path rather than new
import code, so nothing untested touches the database.

The one thing deliberately left out is the daily transaction history. The sheet's rows cannot be
replayed without guessing: one row shows Daily ₹700 and Pass-through ₹200 with no "paid by"
marked, so Slice should fall ₹900 — the sheet says it fell ₹500, which is ₹700 − ₹200.
The pass-through is folded inside Daily on that row and was card-paid. A ledger that disagrees
with its own source is worse than a short one, so balances are set as of 9 December and the
history is still a question.

Verified on the phone: Home reads under plan with 21 days left, Daily ₹0 of the elapsed-day total
(exactly the ten elapsed days of the near, far and Sunday rates), Bills ₹0 of the month's bill
total, and the card's own line has tripped.

A copy of the database as it was before the import is in the session scratchpad.

184 unit tests, no failures.

---

## 10 December 2026 — the four things needed before real entries start

**Backdating.** Quick add was today-only, and the `+` button no longer reached the full form, so
a missed day could not be entered at all. The day word on the quick-add screen is now tappable:
today, yesterday, then the day itself, walking back a week and coming home. The account name
beside it cycles accounts, as before. A quiet line under the keypad — "something else, a move,
money in, an older date" — hands over to the full form for anything quick add deliberately
cannot express.

**Deleting.** This already worked and was simply invisible: tapping any row in Activity opens
the full form, which has a bin in its top bar and a date picker. The help screen now says so.

**Teaching.** A "How this works" screen in Settings: the three ways a payment gets in, how to
fix one, what the app does on its own, what it needs from you, and what it cannot do. Written
for somebody handed the app with no idea why it keeps asking them things.

**Starting fresh.** Settings gains "Start fresh", which empties every account, payment, plan and
tracker, behind a confirmation that says it cannot be undone and suggests backing up first.
`BackupService.startFresh` is the one caller of `clearAllTables` outside restore.

### The honest state of it

Quick add's own save path has still not been exercised end to end on the phone. Twice I set it
up to press the button and twice the device intervened — the first time my taps landed in
another app, the second a message arrived mid-tap. Everything around it is verified: the screen
renders, the amount and account and date bind, the button enables, and the 147 imported
transactions prove the write path and every screen that reads them. But nobody has watched a
payment go in through that button.

---

## 16 December 2026 — Build plan Phase 1: loose ends and quick fixes

The emulator flows in `.github/workflows/screens.yml` now walk every screen on each push, which
also settles the note above: quick add's save path is exercised end to end, twice per run.

- **Ready** gains the design's plan choice. "Set it up now" (the default) opens the plan once,
  over Home, right after setup; "Later, just start logging" goes straight to Home.
- **Opening balances** show each figure flush right with the rupee sign and Indian commas while
  typing (`AmountGrouping`). The field still holds only the digits that were typed.
- **`SerifInput`** used to force every figure to ink. It now keeps a colour the caller chose, so
  the card's owed amount reads red and a deposit reads dim, as the design has them.
- **Home** replaces the ∙∙∙ button with the design's bell (opens reminders) and an initial
  (opens Settings).
- **The + button** is labelled "Quick add" for screen readers, and the flows find it by that
  label instead of a screen position.
- **The share entry** is parked: `ShareCaptureActivity` is no longer a share target. The screen
  and the receipt reader stay in the code for later.
- **CI actions** are pinned to exact commits, each with its version beside it.
- **After review:** the bell and the initial each get a 40dp touch area while still drawing at
  26dp; the setup flow checks each balance shows grouped ("₹42,000"); a forced setup preview
  no longer leaves the plan to open on the next launch.
- **Still open from review:** no flow covers "Set it up now" yet, and leading zeros are grouped
  as typed ("₹00,01,000"); both are cosmetic or coverage, not bugs.

## 16 December 2026 — Build plan Phase 2, part one: trackers and the loan

- **Trackers list** (Accounts → "Trackers and planners"): what leaves every month before any
  spending (the plan's bills and fixed moves, plus any loan EMI the plan doesn't already move),
  then a line per loan and the card bill, and an "Add a loan" row.
- **Loan repayment**: what is still owed, EMIs paid, when it clears, the owed line over the whole
  loan with today marked, what it has cost so far and what is still to come, and a stepper for
  paying a little more each month (₹500 steps) with how much sooner it clears and what it saves.
- **Logging the EMI** writes a loan-payment move out of the account the loan leaves from (or the
  hub), so the balance drops without counting as spending, and adds one payment to the loan.
  A loan's payments are matched by its name, so renaming a loan mid-month forgets that month's.
- **Loan form**: name, amount, rate, term, EMI (empty uses the bank's formula), EMI day, EMIs
  already paid and the account it leaves from. No schema change.
- **`LoanSchedule`** places the months around today, since a loan stores no start date; tested in
  `LoanScheduleTest`.
- **Flow 05_trackers** adds a demo loan, reads its screen, tries paying more, logs an EMI.

## 16 December 2026 — Build plan Phase 2, part two: net worth and lending

- **Lending** (Trackers → "Lent to friends"): what people still owe you, with who, what for,
  since when and how much came back; "Nudge" opens the phone's share sheet with a reminder,
  "Mark settled" logs the rest coming back. "You owe" lists money you borrowed.
- **How the money moves**: a lending is a record of what was agreed. The money itself goes
  through ordinary pass-through entries ("Paid for someone else") that carry the lending's id,
  so balances move and a month's spending never does. What came back is the sum of those
  entries, never stored. If the payment is already in activity, pick "It's already in my
  activity" and nothing new is logged.
- **Database v6**: a `lendings` table and a nullable `lendingId` on transactions
  (`MIGRATION_5_6`). Nothing existing changes. Removing a lending removes the entries it logged.
- **Backup format 3**: lendings, each entry's lending id, and net worth's month-end figures.
  A format 2 file still opens and reads as having no lending (`BackupCodecTest`).
- **Net worth** (Trackers → "Net worth"): spendable and cash, deposits, investments at the value
  typed in, holdings such as EPF, money lent, less the card, each loan and money borrowed.
  By account or by month, with this month's and this year's change.
- **The line** needs history the app never kept, so each month's last figure is saved (kv
  `net_worth_YYYY-MM`) whenever net worth is worked out. A new install starts with one point.
- **CI** now runs the unit tests and fails if the build writes a Room schema that isn't committed,
  printing it so it can be added; a failing flow prints any app crash and the text on screen.
- Not built here: the Goals link at the foot of Lending (Goals is Phase 3), splits between
  several people ("one of two has paid").

## 16 December 2026 — Build plan Phase 3: SIP, EPF and goals

- **SIP** (Trackers → a SIP, or "Add a SIP"): what went in against what was planned, what it is
  worth by the last figure typed in, the year as twelve bars against the promised amount, and a
  missed month with "Catch up". "Log December's ₹3,000" logs the month's instalment.
- **How an instalment moves**: a "Saved" move out of the SIP's account to nowhere the app holds,
  named after the SIP. The balance drops, the month's spending doesn't, and the SIP's value rises
  by the same amount until a new value is typed. Catching up dates the instalment in the missed
  month, so the gap closes. Renaming a SIP renames its instalments; two SIPs can't share a name.
  Removing a SIP leaves its instalments in activity as "<name> (SIP removed)", so a new SIP of the
  same name starts afresh. Editing an instalment (or a loan EMI) in activity no longer asks where
  the money went.
- **Missed months** are counted from the first instalment the app logged up to last month. The
  current month is never missed, and a SIP can't miss more months than its plan has left, so a
  finished one misses none. Months paid before the app came along are typed in on the form.
- **EPF** (Trackers → "Add your EPF", then its own screen): the passbook balance and this year's
  split (your share, theirs, interest), the date it was last copied and when to copy it again
  (every three months). The year is the passbook's, April to March. The line runs from where that
  year began (balance less this year's additions) to the latest figure. The trackers list says when it's time to copy it again, and
  likewise when a SIP's value is more than a month old.
- **Goals** (Trackers → "Goals", and from the foot of Lending): concentric rings, the first goal
  outermost and in the middle, each with a target, what's saved so far, a note and an optional
  month to be full by. Percent rounds, but never reads 100% until the goal is there.
- **Net worth** already counted SIP values and holdings; it now moves as they're added.
- No database change: the `sips`, `holdings` and `goals` tables were already there (and backed up).
- Not built here: reminders as phone notifications (the trackers list asks instead), the EPF
  monthly contribution row, the "interest credited" mark on the EPF line, goals that track a
  figure by themselves (net worth, a card paid in full streak), and "full by … at this rate".
  A SIP's paid months and amounts are counters: deleting an instalment in activity doesn't lower them.

## 16 December 2026 — Build plan Phase 4: the nudge's one-tap amounts, the end-of-day screen

- **The nudge** now offers up to two amounts as buttons: first what you usually pay within ninety
  minutes of leaving that payment app, then what you pay most often at all, ties to the smaller
  amount. A tap logs it as spending named after the app, from the account linked to that app
  (else the first quick-add account, else the first spendable one), marked "needs a category",
  and puts the nudge away. "Other" opens Quick add as before. Android shows three buttons at
  most, so "Nothing" appears only when fewer than two amounts are offered. With no history the
  nudge reads "Nothing was recorded after Slice. Tap to add it." A second tap of the same amount
  within a minute does not log twice.
- **Visit history**: each settled visit to a payment app is remembered (the newest thirty per
  app) in the key-value table, so the amounts can be matched to the app. No database change.
- **The end-of-day screen** (from the 21:30 notification): who owes you, with what is still
  out and "+₹…" with a dot when money came back today; "Add" opens that lending to log it, and
  "Someone else" opens Quick add for money in. "Other money in" lists today's money in. Under
  it, what today looks like so far: the day's spending, "out, across three payments", and how
  far under or over today's share of the plan, with today's day type. "That is the day, done"
  and "Nothing came in" both close it and stop the 21:30 ask for the rest of that day.
- **Debug only**: `--es preview_nudge true` posts the nudge for a Slice visit that just ended;
  `--es open end_of_day` (the notification's own extra) opens the end-of-day screen.
- **Emulator**: flow 07 opens the nudge from the shade, taps an amount and finds it in Activity,
  then opens the end-of-day screen and closes the day. The run now grants the notification
  permission after install.
- **After review**: the under/over line holds daily spending (and payments still waiting for a
  category) against the day type's amount, since bills, fun and one-offs have their own plans;
  a friend who paid back in full today stays on the list as "paid back in full", and the row
  opens that payback; the screen opens once per tap, over Home, not again on rotation.
- **Rebuilt to the agreed design** (Dec 16 redesign, boards Nudge and End of day): the nudge
  reads "Spent something after Slice?" / "Tap an amount to log it." with three actions, the
  amounts and "Other amount" (Quick add with Slice as the payee); swiping it away is the
  "nothing" answer, it has its own "Payment nudges" channel and times out after two hours. The
  end of day is now a bottom sheet over Home (ModalBottomSheet, open at full height, 76dp below
  the top): grabber, "TODAY · 21:30" and Close, the question, the two tabs, 48dp rows held
  together by space, one rule, then the day as one line ("Spent today ₹719", "₹131 under",
  or "no plan yet"), "Done for today" and "Nothing came in". The day's payment list, the big
  figure and the day-type line are gone, as the board has them. The sheet hides while a lending
  or Quick add it opened is on screen, and is back on return to Home. Two palette values from
  the redesign, `label` (#85857F) and `sheet` (#121214), are used by these screens only, until
  the redesign's foundations move every screen onto them.
- Not checked yet: the nudge's timing on a real phone (four to seven minutes after leaving the
  app). That needs one real-phone check.

## 16 December 2026 — Build plan Phase 5: Settings, the month against the last, Again, the summary

- **Settings** is the grouped page from the board: who you are (initial, name, "Google" when the
  sign-in brought a picture, the app version), then *How payments get in* (the nudge and the
  21:30 ask as switches on the stored settings, the home screen shortcut, usage access, automatic
  capture off), *Your money* (the plan with this month's planned figure, Accounts with a count,
  Trackers), *Your data* (back up, restore, start fresh), *What leaves this phone*, and a small
  *More* group with the auto-categorize rules and how this works. Every screen Settings opened
  before still opens from a row: usage access opens reminders and permissions, automatic capture
  and "How this works" open the help screen.
- **The home screen shortcut** is now a dynamic shortcut set at start-up, so the switch can take
  it away (`StateKeys.HOME_SHORTCUT`, absent means on). The manifest shortcut is gone.
- **Month** has a third tab, "Vs last month": each group this month next to last month and the
  change, the month under way against the same days of the last one. "Paid for other people" now
  reads "Pass-through settled". The foot of the month opens the summary.
- **Quick add**'s "Again" row offers the last three different payments, newest first; one with no
  payee goes by its group. A tap fills in the payee, amount, group and account.
- **Quick add's form is labelled.** The first real payment logged from the nudge had nowhere to
  say what it was for, and an unlabelled "today" that did nothing to the saved date. The form is
  now headed "Add a payment", with rows for What for (optional, saved as the note), Group, Paid
  from and Date. Date shows the day and time and opens a calendar, up to today; it now works from
  the nudge too. The board has none of these rows; they were added after use. What for shows on
  the second line in Home and Activity, or as the title when there is no payee, and names the
  payment under "Again". The part above the keys scrolls on a short screen.
  The label a one-tap nudge answer carries, "Logged from the nudge", is not shown or offered as
  what a payment was for (`txWhatFor`). A picked day can never put a payment later than now.
- **Monthly summary** (new screen, from the month): spent against the plan, where most of it went,
  what moved to savings, what was kept (money in less spending), and every month of the year by
  what it kept. The sums are in `domain/MonthSummary.kt` with `MonthSummaryTest`.
- No database or backup format change.

## 28 December 2026 — No Google sign-in, and no internet permission

- **Google sign-in is out.** The first setup screen asks for your name and nothing else, and a name
  already saved stays as it is. `auth/SignIn.kt`, the OAuth client id in the build and the
  Credential Manager and Google ID libraries are gone. All of it can be brought back from git
  history. `googleWebClientId` in `local.properties` no longer does anything.
- **`INTERNET` went with it**, since sign-in was the only reason for it. ML Kit's usage logging asks
  for it as well, and for `ACCESS_NETWORK_STATE`, as does WorkManager for the second, so the
  manifest removes both by name. This replaces the permission change of 10 December.
- **What the app says is true again**: setup, Settings, the help screen and the permissions screen
  all say nothing is sent. Settings no longer has a "Google" or "not signed in" line under your name.
- **The release check** fails if the release APK holds `INTERNET`.
- ML Kit stays: its text model is bundled and needs no network. Whether to keep it while shared
  receipts are parked is a separate decision.
- No database or backup format change. The stored `profile_picture` key is left alone, unread.

## 28 December 2026 — ML Kit is out

- **ML Kit**, the on-device text reader for shared receipts, is gone, with the sharing screen that
  used it (`share/`). Nothing had opened that screen since the MVP plan. The debug APK drops from
  28.9 MB to 14.5 MB, and Google's usage-logging library goes with it.
- **The reading rules stay**: `domain/receipt` and its tests need no ML Kit.
  `docs/RECEIPT_OCR_PLAN.md` says what to bring back from git history.
- **The release check** now fails, rather than warns, if the usage-logging library returns.
- No database or backup format change.

## 29 December 2026 — The plan starts the day you do

- **Someone who starts part way through a month** was held to the whole of it: set up on the 29th
  with a plan, Home said a month's budget "under plan", because nothing before that day was logged.
- The plan now counts from the first account's opening balance, or the first spending logged if
  that is earlier (`PlanInput.startsOn`, worked out from what is already stored). Daily budgets
  and bills from before that day are left out, and that month adds its share of the fun pot, so an
  unlogged half month is not carried into the next. Months before it plan nothing.
- Home's dashed line starts on that day, and Month's average day is over the days counted. The
  plan screen and Settings still show what a full month is planned at.
- `PlanFromFirstDayTest`. No database or backup format change.
