# MVP plan, and the stack it is built on

Written 10 December 2026. This supersedes the capture sections of `docs/APP_PLAN.md`
and `docs/RECEIPT_OCR_PLAN.md`; both stay in the repo as the record of what was tried.

## The decision that shapes the MVP

Automatic capture does not work on this phone, and we proved it rather than guessed:
SBI stopped sending transaction SMS in November, neither GPay nor Slice posts a
notification for a payment, and reading the payment screen with an AccessibilityService
makes UPI refuse the payment outright.

So the MVP does not try to be clever. **You log payments by hand, and the app's whole
job is to make that cost a few seconds and to remind you when you forget.** Shared-receipt
OCR is parked — the parser and templates are written and unit-tested, but nothing in the
MVP depends on them.

### In the MVP

- Manual entry: quick add from the home screen shortcut and the centre button.
- The nudge: you opened a payment app, four minutes passed, the app asks once.
- The end-of-day prompt: "anything come in today?" — money received is almost never
  logged in the moment, so it gets its own catch-up at the end of the day.
- Onboarding: six screens, one question each, starting with your name.
- The ledger: accounts, hub/spend roles, a credit card whose balance is what you owe.
- Home, Activity, Month, Accounts, monthly reconcile.
- Trackers: loan repayment, the card's monthly bill, SIP planned vs actual, EPF.
- Goals with concentric progress.

### Not in the MVP

- Shared-receipt OCR (the reading rules stay; the screen and ML Kit are in git history).
- Bank SMS reading (removed, tagged `sms-capture-v1`).
- Screen reading of any kind (removed, tagged `screen-capture-v1`).
- CSV import from the old sheet, cloud backup, sharing between the three of us.

## The nudge, precisely

The target is four minutes after you leave a payment app. What Android actually permits:

- We cannot be told when another app opens. Without the AccessibilityService, the only
  signal is `UsageStatsManager`, which must be polled.
- `WorkManager`'s shortest periodic interval is fifteen minutes, which is where the old
  fifteen-minute figure came from. It is a scheduler limit, not a design choice.

What shipped: a four-minute **inexact** `AlarmManager` alarm that re-books itself each time
it fires, plus the fifteen-minute worker kept on as a net for when the phone was asleep and
the alarm was deferred. Both call the same check, so there is one set of rules.

Inexact is the deliberate part. An exact alarm needs `SCHEDULE_EXACT_ALARM`, a permission
meant for calendars and timers, and it would wake a sleeping phone to ask about a payment.
Inexact means the system delivers it when the phone is already awake.

Four minutes is also a rule now, not just a schedule: `NudgeRules.SETTLE_MS`. A visit that
ended less than four minutes ago is not asked about yet, however often the check runs.

- Typical nudge latency: four to seven minutes after you close the payment app.
- Worst case, phone idle in a pocket: it waits for the next time the device wakes.
- Anything the nudge misses, the end-of-day prompt catches.

What the nudge offers: "Spent something after Slice?" with up to two amounts as one-tap
buttons (what you usually pay right after that app, then what you usually pay at all) and
"Other amount", which opens Quick add with the app filled in as the payee. Those are three
actions, Android's limit. Swiping it away means nothing was spent, so there is no button for
that, and it removes itself after two hours. It posts on its own notification channel. A tap
logs the payment straight away, marked as needing a category.

Rules that do not change: one nudge per payment-app session, never a second for the same
session, nothing at all between 23:30 and 07:30, and a payment logged by hand within
ninety minutes of a nudge merges into that row rather than adding one.

## Onboarding — six screens, one question each

1. **Your name.** Typed, and used only to greet you.
2. **Your accounts.** Add each one by name and kind.
3. **Roles.** Which account the salary lands in (the hub), which you spend from.
4. **A credit card?** Limit, statement day, due day — or skip.
5. **Today's balances.** One figure per account; this is the ledger's starting point.
6. **Ready.** Turn on the nudge, grant usage access, start logging.

The plan — day types, pots, bills, moves — is deliberately *not* in onboarding. It is
offered on screen six as "set this up now, or later", because nobody can answer "what
does a normal day cost you" in their first minute with an app.

## Trackers — one section, five screens

Reached from Accounts, not from the tab bar: these are weekly and monthly screens, and
the tab bar is for the daily loop.

| Tracker | The question it answers |
|---|---|
| Loan repayment | How many EMIs left, how much interest, what does paying extra do |
| Card bill | What will this month's bill be, and is the money for it there |
| SIP planned vs actual | Did I actually invest what I said I would, and what is it worth |
| EPF | What has gone in this year, mine and theirs, and where it stands |
| Net worth | Is the line going up |
| Lending | What is out with friends, and what came back |

Built so far: the trackers list, Card bill, Loan repayment, Net worth and Lending. Earlier versions of this file
called net worth and lending built before they were.

Current value for SIP and EPF is typed in by hand — the app has no market data and will
not be fetching any.

## The stack

**Native Kotlin with Jetpack Compose. Nothing else.** This was an open question and it
is now closed, so there is one answer to build against.

Why not the alternatives:

- **Flutter / React Native** — there is no second platform. Three people, three Android
  phones. Both frameworks would also put a bridge between us and the two platform APIs
  the product depends on: `UsageStatsManager` for the nudge and `AlarmManager` for its
  timing. And the domain layer — money, the plan calculator, dedupe — is already pure
  Kotlin with tests behind it.
- **Kotlin Multiplatform** — pays for itself when an iOS target appears. Until then it
  is a source-set tax on a one-platform app.
- **Views and XML** — the design language is hairlines, bespoke charts and one morph
  transition. Compose draws all three in less code than a `RecyclerView` adapter takes.

What that means concretely:

| Layer | Choice | Note |
|---|---|---|
| UI | Compose, Material 3 as a *dependency only* | Our own `MoneyTheme` tokens; M3 components are used sparingly, because the design has no cards and no filled chips |
| Type | Instrument Sans + Instrument Serif, bundled | Both OFL. No downloadable fonts, no network at render time |
| Charts | Compose `Canvas` by hand | A line, bars, and concentric rings. A chart library would fight every rule in `docs/DESIGN_LANGUAGE.md` |
| Navigation | Navigation Compose, type-safe routes | ~20 destinations now; a hand-rolled state holder stops paying off around eight |
| Data | Room, exported schemas, migrations | Already at v3 |
| Settings | DataStore (Preferences) | Replaces the odd `SharedPreferences` left over |
| Background | AlarmManager for the nudge, WorkManager for the daily prompt and backup | See the nudge section for why both |
| Auth | None | You type your name. Google sign-in was taken out on 28 December 2026 |
| DI | `AppContainer` by hand | No Hilt. It has stayed readable through nine milestones |
| Money | `Long` paise everywhere | Never `Double`, never `Float` |

### The internet permission

The app does not have it. It was declared for a while, for Google sign-in and nothing else;
sign-in was taken out on 28 December 2026 and the permission went with it. So the promise is
the original one again:

> This app has no internet permission, so it cannot send anything. Your ledger is a file on
> this phone. There is no server, no sync, no analytics, and no copy of your money anywhere
> else, except a backup you save yourself.

The first-run screen, Settings and the help screen all say so, and it can be checked with
`aapt2 dump permissions`. The manifest removes the permission by name, so no library can add it,
and the release check fails if it comes back.

## Build order

- **A — the loop.** Onboarding 1–6, quick add, the nudge, the end-of-day prompt, Home,
  Activity. Nothing else matters until logging a payment is a habit.
- **B — the month.** Month, Accounts, reconcile, the plan screen.
- **C — the trackers.** Card bill first (it is the one with a deadline), then loan
  repayment, then SIP and EPF. Goals with concentric rings. (Built: card bill, loan,
  net worth and lending in build plan Phase 2; SIP, EPF and goals in Phase 3.)
- **D — keeping it.** Release keystore, SAF backup and a restore drill on a second phone.
- **Later.** Shared-receipt OCR wired back up; CSV import; bank SMS if SBI ever resumes.
