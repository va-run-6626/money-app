# PROGRESS

Resume point for a fresh session. Read `SPEC.md` first (domain rules), then `PLAN.md` (tasks).

_Last updated: 2026-12-07, after M0._

## Status at a glance

| Milestone | State |
| --- | --- |
| M0 scaffold, build, app shell | **done** — build green, 17 tests pass, running on the phone |
| M1 data layer, manual entry, list | in progress — Room schema, DAOs, repositories written; screens next |
| M2 SMS capture | not started |
| M3 accounts + reconcile | not started |
| M4 plan + month + home | not started |
| M5 backup | not started |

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

## In progress — M1

Written: Room entities for every table the whole app needs (accounts, sms_senders, categories,
transactions, plan_*, parser_rules, needs_review, reconcile_log, scan_state, kv), converters, DAOs,
`MoneyDatabase`, first-run seeder (category **groups** only, no amounts), and the account, category
and transaction repositories. `Money` (Long paise, Indian grouping) and `MoneyClock`
(`Asia/Kolkata`) are done and unit-tested — 17 tests.

Left: manual entry screen, transaction list screen, wiring both into the shell, repository tests.

## Next

- **M2** SMS capture: parser + rules, receiver, catch-up scan, dedupe, transfer pairing,
  Needs review inbox, categorize notification, Test parser screen, onboarding.
- **M3** accounts + expected balances + nightly reconcile.
- **M4** plan settings + month view (plan vs actual, drift, Fun carry-over) + home dashboard.
- **M5** backup: JSON + CSV export to a SAF folder, daily worker, import/restore.

## Known issues / watch-outs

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
