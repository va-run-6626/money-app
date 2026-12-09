# The whole app, end to end

Written after capture finally settled, because the shape of everything else depends on it.

## 1. What this is for

You kept a money sheet and it lagged, because every payment had to be typed in at night from
memory. The app was meant to fix the lag by capturing payments automatically and keeping the
sheet's logic: plan versus actual, running balances, and a nightly check against the bank.

Three people use it — you, with a salary window of the 13th to the 20th, and two friends on fixed
salary dates. One sideloaded APK, no accounts, no server, no `INTERNET` permission.

## 2. The thing we learned, which changes the plan

**Automatic capture is not available on this phone.** Every route was tried against real payments,
not assumed:

| Route | What happened | Status |
| --- | --- | --- |
| Bank SMS | Slice texts (233 messages), **SBI has sent nothing since 23 Nov** | built, dormant, tagged `sms-capture-v1` |
| App notifications | GPay and Slice posted nothing for two live test payments | removed, tagged |
| Accessibility screen reading | Captured a real ₹1 payment correctly — then **UPI refused to let payments happen at all** | removed, tagged `screen-capture-v1` |
| Usage nudge | Can see that an app was opened, never the amount | built |
| **Shared receipt + OCR** | **Reads four real receipts correctly** | **the main path** |

So the honest design is: **the user shares a receipt, or types it in seconds.** Everything else in
the app — the plan, the balances, the reconcile — is unchanged in value, but it now has to be fed
deliberately rather than silently.

That makes **the cost of logging one payment the single most important number in the project.** If
it takes ten seconds, the ledger stays true and the sheet is finally replaced. If it takes a minute,
this app lags exactly like the sheet did, and nothing has been gained.

## 3. A day, as it should feel

**Buying tea, ₹40.** Pay in Slice. Either share the receipt into Money (3 taps: Share → Money →
Add) or, if the receipt is gone, open Quick add from the home-screen shortcut and tap ₹50 → Daily →
Add. Target: **under ten seconds, no typing of names or dates.**

**A payment missed.** Fifteen minutes later the nudge asks "Did you pay with Slice?" — tap it, and
the quick-add opens with the account already chosen.

**11:15 pm, the old habit.** Open Accounts → Reconcile. Type each real balance from the bank app.
Expected versus actual, difference, one tap to accept an adjustment. The gap tells you what was
missed, which is the real safety net now that capture is manual.

**Salary day, somewhere between the 13th and the 20th.** Home shows the checklist: hub → spend,
SIP, EF, wants, loan payment, card bill. One tap each to log.

**Month end.** Month view: plan versus actual per group, drift, the Fun pot carried forward.
Then (not built yet) month-end values and net worth.

## 4. What exists today

**16 screens** — Home, Activity, Accounts, Month, Settings, plus Reconcile, Plan, Manual entry,
Quick add, Share receipt, Merchant rules, Backup, Permissions.

**The rules, all pure Kotlin and unit-tested** — `Money` (Long paise, Indian grouping), `MoneyClock`
(Asia/Kolkata), `BalanceCalculator`, `PlanCalculator` (daily budgets by day type, bills, Fun
carry-over, drift, salary window), `Capture` (dedupe, transfer pairing, merge into a hand-typed
row), `MerchantMatcher`, `PaymentTextParser`, and the receipt template engine.

**15 tables** at schema v3 with migrations and exported schemas. **Backup** to a folder you pick,
daily, with restore. **111 tests**, four of them over real recogniser output.

## 5. What is missing

**Against the sheet** (the original reason for the app):

- Loans: schedule, repaid-to-date counting only past-dated payments, clears-by date
- Goals: EF trigger and target (6 × monthly essentials), wants fund, net-worth target
- Month-end values: FD/MOD, investments, EPF — and **net worth**
- Monthly summary: one row per month
- CSV import of the sheet's history, so the app starts with your past, not empty

**Against daily use** (the thing that decides whether this survives):

- No guided first run: three people have to set up accounts, senders, plan and permissions by hand
- Quick add has no memory — no recent payees, no "same as last time"
- The share screen is only reachable from another app's share sheet, never from inside Money
- Uncategorised payments have no dedicated inbox; they sit inline in Activity
- Pass-through (paid for someone, got it back) has no helper, though the data model supports it

**Against being trusted with real money:**

- **Debug signing.** Every reinstall from a different machine wipes the database. This has already
  bitten once. A fixed release keystore is the single highest-value piece of plumbing left
- Restore has never been exercised against a real backup on a real phone
- Nothing warns if the last backup is old

## 6. The plan

### Phase A — make the everyday path cost seconds *(do first)*

The app lives or dies here. Everything in this phase is small.

1. **Quick add with memory**: recent payees as chips, "repeat last payment", remember the last
   account per app. Target three taps for a typical spend.
2. **Share receipt from inside the app**: a button on Home and Activity that opens the system
   picker, so a screenshot taken earlier can still be captured.
3. **Uncategorised inbox**: one screen listing everything needing a category, with the two
   most-used categories as one-tap answers.
4. **Guided first run**: accounts (with presets) → plan basics → permissions → first payment.
   Needed before either friend can use this at all.
5. **Pass-through helper**: record "paid ₹900 for 3 people, my share ₹300" in one go.

### Phase B — finish the sheet's logic

6. **Loans** (Room v4): schedule, repaid-to-date from past-dated payments only, clears-by date.
7. **Goals**: EF trigger and target, wants fund, net-worth target.
8. **Month-end values and net worth**: `spend + hub + FD/MOD + wants + investments + EPF − card
   owed − loans`, with EF already inside hub + FD/MOD and never double counted.
9. **Monthly summary**: one row per month, the view the sheet opened with.
10. **CSV import** of the sheet's history, so month-over-month comparisons work from day one.

### Phase C — trust and distribution

11. **Release keystore**, signed builds, and an install guide for three phones.
12. **Backup drill**: export, wipe, restore, verify — once, for real.
13. **Backup staleness warning** on Home.

### Phase D — capture, opportunistically

14. More receipt templates and fixtures (Paytm, money received, card spends).
15. **Restore SMS capture if SBI's alerts come back** — it is one command away and already tested.
16. Statement import (CSV/PDF) as a monthly backstop that catches whatever was missed.

## 7. Decisions worth making now

- **Phase A before Phase B.** The sheet's remaining logic is worth nothing if payments do not get
  logged. This is the recommendation.
- **The receipt share is the primary path**, quick add is the fallback, and the nudge is the
  reminder. Build for that order.
- **v1 is "replaces the sheet for one person"** — you — not "handles everything three people might
  want. The friends get it after Phase C.
- **SMS stays deleted** until a bank text actually arrives. Restoring dead code costs nothing to
  defer and the tag is there.

## 8. What could still go wrong

- **Entry fatigue.** The real risk. Mitigated by Phase A and measured by one question: at the end
  of a week, does the nightly reconcile show a small difference or a large one?
- **The rupee sign.** Recognisers read ₹ as `T`, as `7`, or not at all. Handled by offering both
  readings rather than guessing, but it means the amount must be *looked at* before saving.
- **Three divergent users.** Two friends with fixed salaries use a different plan shape. Nothing in
  the data model is personal to one person, but this has never been tested with a second user.
- **A reinstall wiping real data** until Phase C lands. Export before any install from a new machine.

## 9. Done, for v1

- [ ] A typical payment is logged in under ten seconds, from a receipt or by hand
- [ ] A new phone can be set up without instructions
- [ ] Nothing needing a category is ever lost from view
- [ ] Month view answers "am I over, and on what" without a spreadsheet
- [ ] Reconcile agrees with the bank at the end of a week
- [ ] A signed build installs over the previous one and keeps the data
- [ ] A restore has been performed successfully at least once
