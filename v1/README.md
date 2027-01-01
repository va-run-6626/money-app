# Money, version 1

A small app that answers three questions: what am I worth, what came in and went out this month,
and how much of my loans is cleared. Everything is typed by hand and kept on the phone. It uses
the internet for one thing only: filling in your own Google Sheet, if you connect one.
A backup goes to a file you choose.

It is a separate app (`com.moneytracker.v1`, shown as **Money V1**), so it installs beside the
older one in `app/` and never touches that app's entries.

## How it counts

- Only what was typed is stored. Every balance and total is worked out from it in
  `domain/Ledger.kt`.
- **Came in** and **Went out** change net worth. **Moved** and **Loan repaid** do not.
- "Up since" counts earned minus spent. A change in an investment's value is shown separately.
- When a bank or card balance is off, the app asks whether the difference was spent, moved or repaid,
  and offers what fits: the same amount moved before, or the card's whole bill. Only "I don't know"
  books it as a correction. Correcting an investment changes its value only.
- A chit fund is its own savings account. Instalments are moved into it and the payout is moved out, so
  neither counts as spent or earned. After an early payout it shows what is still owed.
- Nothing can be dated before the day setup was finished, because the starting balances already
  include it.

## Backup

**Balances > Backup** asks for a place through Android's file picker, and Google Drive is the one to
pick. Each save then rewrites that one file and reads it back. Home says so while there is no backup,
when it is out of date, or when it is only on the phone. On a new phone, **Restore a backup** on the
first setup screen reads the file and carries on using it. It only works while the app is empty, so
it can't replace anything. The sheet's link isn't in the file, and has to be pasted again.

The app needs no extra permission for this, and never sees any other file.

## The days in colour

Under **Set a daily budget** goes one amount for most days, any weekdays that differ, and an optional
monthly amount for Fun. Each day is then one shade of coral, brighter the further over budget it went:
within, up to 25% over, up to 50% over, and beyond. A day with nothing entered is only an outline, and
can be marked as one where nothing was spent.

Only money that went out as **Daily** counts. Fun fills its own bar, and what is left of it, or
overspent, carries into the next month. A changed budget applies from that day on. The rules are in
`domain/Heat.kt`.

## The game

Each month has one boss, with a square for every night. Closing a day means checking the balances
against the bank apps, and knocks off a square for each open night up to today. On most nights only the
account that paid for most of the last week is checked; all of them are on Sundays, on salary day, on the
month's last night and after two or more missed nights. The last square falls only if net worth was at or
above the next level on the month's last night. Otherwise the boss comes back whole next month.

- Level 1 is the net worth at the start. Levels are about a quarter of a month's income apart. Both are
  stored once, so later edits don't move them, and a level is never lost.
- One missed night keeps the count of days in a row; two start it again. Overspending never does.
- Closing a day with nothing entered leaves it empty until you say you spent nothing.
- Each loan is a smaller boss, and repaying takes squares off it.

The rules are in `domain/Game.kt`.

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
  typed in the app. An ended day with no entry says "Nothing entered", or "Spent nothing" if you said
  so. Other days keep their plan. The plan under a replaced day is kept in a hidden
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
