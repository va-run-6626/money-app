# Money, version 1

A small app that answers three questions: what am I worth, what came in and went out this month,
and how much of my loans is cleared. Everything is typed by hand and kept on the phone. It uses
the internet for one thing only: filling in your own Google Sheet, if you connect one.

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

## The days in colour

Under **Set a daily budget** goes one amount for most days, any weekdays that differ, and an optional
monthly amount for Fun. Each day is then one shade of coral, brighter the further over budget it went:
within, up to 25% over, up to 50% over, and beyond. A day with nothing entered is only an outline, and
can be marked as one where nothing was spent.

Only money that went out as **Daily** counts. Fun fills its own bar, and what is left of it, or
overspent, carries into the next month. A changed budget applies from that day on. The rules are in
`domain/Heat.kt`.

## The payment nudge

Off until it is turned on under **Balances > Payment nudge**. Then, 8 seconds after Google Pay, PhonePe
or Slice is opened, a notification asks about a payment and tapping it opens Add. It needs usage
access, which says which app is open and nothing more. Accessibility would be quicker, but payment
apps block it.

## The Google Sheet

`sheet/Code.gs` is a script that lives inside the sheet. After each save, and when the app is
opened, the app sends it everything it holds; the script works out the day rows from that. So edits
and deletes correct the sheet, and sending twice changes nothing. It only goes from app to sheet.

- From the day setup was finished, a day that is over, or that has an entry, shows only what was
  typed in the app. Other days keep their plan. The plan under a replaced day is kept in a hidden
  tab; **Money V1 > Put the plan back in every day** restores it.
- The **App** tab lists the entries and compares each balance with the sheet's own.
- Accounts are matched by name (SBI, Slice) or kind (card, investment). Anything else, such as cash,
  is listed as having no column. Month-end values are still typed in the sheet, and a new loan has to
  be added to its Loans tab.

To connect: in the sheet, **Extensions > Apps Script**, paste `Code.gs`, then **Deploy > New
deployment > Web app**, run as **Me**, access **Anyone**. Paste the link it gives into
**Balances > Google Sheet**. Anyone with that link can write to the sheet, so treat it as a password.
Never commit it.

## Build

```bash
./gradlew :v1:testDebugUnitTest   # V1_SCREENS=1 also saves pictures to v1/build/screens
./gradlew :v1:assembleRelease     # needs the four moneyV1* signing properties
```

Updates install over the app, keeping its entries, only when they are signed with the same key.
The key is not in this repository. The properties are `moneyV1StoreFile`, `moneyV1StorePassword`,
`moneyV1KeyAlias` and `moneyV1KeyPassword`; raise `appVersion` in `v1/build.gradle.kts` each time.
