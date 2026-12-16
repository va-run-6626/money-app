# Design language

The canvas is the source of truth for screens; this file is the source of truth for
tokens, so the Compose code and the artboards cannot drift apart.

Canvas: Claude artifact "Money — Product Design System & Screens" (16 boards).

## The rule that shapes everything

No cards. Nothing sits in a filled, bordered box. Sections are divided by a 1px
hairline that bleeds to both screen edges and by 16–26dp of space. Charts run the
full width of the phone and fade into the page. The only decoration on a screen is
one soft radial gold wash at the top, fully transparent before it reaches content.

If an element needs a border to be understood, the layout is wrong.

## Colour — nine values, no more

| Token      | Hex / value          | Used for                                  |
|------------|----------------------|-------------------------------------------|
| page       | `#0A0A0B`            | window background, everywhere             |
| ink        | `#F5F5F3`            | primary text, amounts                     |
| muted      | `#9B9B94`            | second lines, non-spending amounts        |
| dim        | `#6A6A64`            | labels, inactive tabs, captions           |
| faint      | `#4E4E49`            | footnotes, "of 5,400" denominators        |
| hairline   | ink @ 7%             | section rules                             |
| hairline-2 | ink @ 4.5%           | rules between rows inside a section       |
| accent     | `#D9A94C`            | one thing per screen (see below)          |
| good       | `#5FB487`            | under plan, money in, settled             |
| owed       | `#D96A5E`            | card balance, a shortfall, a down month   |
| raised     | `#1A1A1C`            | the avatar circle on Home                 |
| label      | `#85857F`            | labels and footnotes on redesigned screens |
| sheet      | `#121214`            | a bottom sheet's surface (end of day)     |

The Dec 16 redesign lifts labels to `label` so every text colour passes 4.5:1. Until its
foundations land everywhere, only the redesigned screens (the nudge and end of day) use
`label` and `sheet`; then `label` replaces `dim`.

Accent means exactly one of two things: *this is what to do next*, or *this is the
figure you came for*. A 5dp gold dot on a ledger row means the app had to guess and
wants one tap. Category colours were tried and removed — they turn a screen into
confetti.

## Type — two faces, both OFL, both bundled

- **Instrument Serif** 400 — money and questions only.
  54sp hero amount, 44sp section figure, 30sp screen question.
- **Instrument Sans** 400/500 — everything else.
  21sp screen title (500), 13.5sp row, 12.5sp secondary, 11sp footnote,
  9sp caption at 0.2em tracking, uppercase.

Every figure uses tabular numerals (`font-feature-settings: "tnum" 1`, or
`FontFeature.TabularFigures` in Compose). A real minus sign (U+2212), never a hyphen.

## Parts

- **Tabs** are text. Active = ink + a 1.5dp gold underline. Never a filled pill.
- **Rows** are 44–50dp, two lines, amount right-aligned. No leading icon tiles.
- **Meters** are 2dp. Gold for the group nearest its limit, ink @ 45% for the rest.
- **Switches** 34×19dp, hairline border; on = gold fill with a page-coloured knob.
- **Buttons** — one solid gold button per screen, 14dp radius, and it names the
  amount back to you ("Add ₹240 to Daily"). Secondary actions are quiet text.
- **Nav bar** 72dp, no border and no fill: the page fades out underneath it. The
  centre add button is a flat 42dp gold circle, not a raised FAB.

## Charts — one per screen, one question each

- Home: *am I ahead of plan today?* A cumulative line against a dashed plan line.
- Month: *which days caused the drift?* One 3dp bar per day, future days left faint.
- Goals: *how do all of them stand at a glance?* Concentric rings, 2.5–3dp, one per
  goal, the one that matters outermost, its figure in the middle. Never a donut with
  slices. A streak is not a percentage, so it gets twelve segments instead of a ring.
- Net worth / Summary / EPF: a 12-month area, and a 2dp bar beside each month's figure.
- Loan repayment: what you still owe, month by month — solid to today, dashed after.
- Card bill: the statement cycle as one line, with ticks for today, statement and due.

No pie charts, no axis boxes, no colour as the only signal.

## Motion — the whole budget

1. The gold add button stretches into the quick-add sheet and becomes that sheet's
   primary button: the thing you touched is the thing you press. 220ms, ease-out.
   The page behind dims to 45% and does not move.
2. Amounts count up over 300ms when a figure changes.

Nothing else in the app moves.

## Money and time, written the same way every time

- Whole paise in a `Long`. No `Double`, no `Float`, anywhere.
- Indian grouping always: ₹1,92,880 · ₹9,412 · ₹40.
- The card's balance is what you owe — a positive number in the owed colour.
- Moves between your own accounts and reconcile adjustments are grey, and are
  never counted as spending.
- Every instant is Asia/Kolkata, whatever the phone's zone says.
