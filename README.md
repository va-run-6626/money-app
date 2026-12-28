# Money — personal money tracker (Android)

Offline-only money tracker for one phone. It captures payments from bank SMS, asks what each one
was for, and keeps plan-vs-actual, running balances and a nightly reconcile. Everything stays on the
device: the app does **not** hold the `INTERNET` permission (the manifest also takes out the one a
library asks for), and has no analytics and no HTTP client. The only way data leaves is a backup
*you* export to a folder *you* pick.

Read [SPEC.md](SPEC.md) for the domain rules, [PLAN.md](PLAN.md) for the task breakdown and
[PROGRESS.md](PROGRESS.md) for where the build currently stands.

## Requirements

- JDK 17 or newer (JDK 21 used here)
- Android SDK with platform 36 and build-tools; `local.properties` must point at it:
  `sdk.dir=/Users/you/Library/Android/sdk`
- A phone on Android 8.0 (API 26) or newer

## Build

```bash
./gradlew test            # unit tests: parser, dedupe, money and plan maths
./gradlew assembleDebug   # debug APK
```

The APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

## Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r` reinstalls over an existing copy and keeps its data. Updates only install in place while the
signing key stays the same — the debug key is per-machine, so always install from the same machine
until release signing with one shared keystore is set up (listed under *Later*).

To read the app's own log while testing capture:

```bash
adb logcat -s MoneySms:V MoneyWork:V
```

## Permissions, and the sideload catch

On first run the app asks for:

| Permission | Why |
| --- | --- |
| `RECEIVE_SMS` | catch a payment the moment the bank texts |
| `READ_SMS` | catch-up scan of the inbox, so nothing is missed if the receiver didn't run |
| `POST_NOTIFICATIONS` | the "what was this?" prompt (Android 13+) |

Android 13+ blocks SMS permissions for **sideloaded** apps until you unblock the app once:

1. Long-press the app icon → **App info**
2. Tap **⋮** (top right) → **Allow restricted settings**
3. Return to the app and grant the permissions

The onboarding screen detects this state and shows the same steps.

## Project layout

```
app/src/main/java/com/moneytracker/
  data/        Room entities, DAOs, repositories
  domain/      pure Kotlin: money, time, balances, plan maths, SMS parser
  sms/         receiver, catch-up scanner, WorkManager jobs, notifications
  ui/          Compose screens (Home · Activity · Accounts · Month · Settings)
  di/          AppContainer (manual DI)
app/src/test/   JUnit tests for everything in domain/
```

`domain/` has no Android imports on purpose, so the maths and the parser are testable on the JVM
without Robolectric or a device.

## Backup

Settings → Backup: pick any folder (local, or a cloud provider's folder such as Google Drive via the
system file picker) and the app writes a JSON snapshot plus a transactions CSV, re-exported daily.
Restore reads the JSON back and refuses a file written by a newer schema version.
