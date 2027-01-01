# Money, version 1

A small app that answers three questions: what am I worth, what came in and went out this month,
and how much of my loans is cleared. Everything is typed by hand and stays on the phone; the app
has no internet permission.

It is a separate app (`com.moneytracker.v1`, shown as **Money V1**), so it installs beside the
older one in `app/` and never touches that app's entries.

## How it counts

- Only what was typed is stored. Every balance and total is worked out from it in
  `domain/Ledger.kt`.
- **Came in** and **Went out** change net worth. **Moved** and **Loan repaid** do not.
- "Up since" counts earned minus spent. A change in an investment's value is shown separately.
- Correcting a bank or card balance adds the difference as money that came in or went out.
  Correcting an investment changes its value only.
- Nothing can be dated before the day setup was finished, because the starting balances already
  include it.

## Build

```bash
./gradlew :v1:testDebugUnitTest   # V1_SCREENS=1 also saves pictures to v1/build/screens
./gradlew :v1:assembleRelease     # needs the four moneyV1* signing properties
```

Updates install over the app, keeping its entries, only when they are signed with the same key.
The key is not in this repository. The properties are `moneyV1StoreFile`, `moneyV1StorePassword`,
`moneyV1KeyAlias` and `moneyV1KeyPassword`; raise `appVersion` in `v1/build.gradle.kts` each time.
