# Plan — reading a shared receipt with per-app templates

> **28 December 2026:** the sharing screen and ML Kit are out of the app, since nothing opened
> them. The reading rules in `domain/receipt` and their tests stay. To pick this up again, bring
> back the `share` folder, its manifest entry and the ML Kit library from git history.

## Why this, and why it failed the first time

Sharing a receipt is the only capture route left standing. Bank SMS works but SBI has been silent
since 23 November; payment apps post no notification; reading the screen with an accessibility
service makes UPI refuse to pay at all. Sharing is also the only route where **the user decides**
what gets captured, which removes every false-positive risk the other routes carried.

The first attempt (tag `sms-capture-v1`) did work end to end — it read a screenshot on the device
and captured ₹237 — but it failed on both real receipts because it threw away the one thing a
receipt has in abundance: **layout**. The recogniser returns a box per line; the old code flattened
everything to `a · b · c` and ran a regex over it.

Here is exactly what the phone produced, which is what this design has to handle:

**Google Pay, details pane**
```
UPI transaction ID · 100000000001 · To: Example Payee · •.0000@slc · To Example Payee ·
State Bank of India 4415 · M · Pay again · Google transaction ID · CICAgLiO6aubMw ·
Completed · 7 Dec 2026, 11:49 pm · From: ACCOUNT HOLDER (State Bank of India) · ...
```
No amount anywhere — it is in large type above this pane. A flat regex cannot invent it; a template
that knows "the amount is the largest text near the top" can at least say *the amount is missing*
instead of silently finding nothing.

**Slice, transfer receipt**
```
Self transfer of 100 · To SBI · 07 Dec '26, 11:57 pm · Notes: self transfer · Details ·
From: slice savings · XX6320 · POWERED E · Transfers · UPI Transaction ID ·
NEFO53a6101849b4a938Oe Off8b4e6509 cb · RY · UPID
```
The amount has **no ₹ symbol** and the reference is mangled (`NEFO53a…` for `NEFT…`). Note also
`POWERED E`, `RY`, `UPID` — OCR noise from decorative text, which a template can ignore by position.

## The shape of the fix

Keep every pixel of spatial information until the last possible moment.

```
image → OcrSnapshot(lines with normalised boxes) → template match → field rules → ParsedReceipt
                                                 ↘ (no template) ↘ generic text rules
```

### 1. `OcrSnapshot` — the structured reading

```kotlin
data class OcrLine(
    val text: String,
    val left: Float, val top: Float, val right: Float, val bottom: Float,  // 0f..1f
    val confidence: Float?,
)
data class OcrSnapshot(val lines: List<OcrLine>, val sourceWidth: Int, val sourceHeight: Int) {
    val heightOf: (OcrLine) -> Float   // bottom - top, the "how big is this text" signal
}
```

**Everything is normalised to 0..1 of the image.** That is what makes a template survive a different
phone, a different density, a cropped screenshot or a scaled-down share — the "resize according to
the template" part. A rule says "top 40% of the image", never "y < 600px".

### 2. Field rules — small, composable, pure

```kotlin
sealed interface FieldRule {
    data class LargestTextIn(val band: Band, val pattern: Regex) : FieldRule
    data class SameLineAfter(val label: Regex, val pattern: Regex?) : FieldRule
    data class LineBelow(val label: Regex, val maxGap: Float, val pattern: Regex?) : FieldRule
    data class LineRightOf(val label: Regex, val maxGap: Float) : FieldRule
    data class FirstMatching(val pattern: Regex) : FieldRule
    data class Fallback(val rules: List<FieldRule>) : FieldRule
}
data class Band(val top: Float, val bottom: Float)
```

`LineBelow` is what reads GPay's two-line `To:` / `Example Payee`, and `LargestTextIn` is what
finds an amount with no currency symbol: on a receipt the amount is always the biggest thing on
the screen. That single rule fixes the Slice case without inventing a looser regex that would start
reading dates and reference numbers as money.

### 3. Templates

```kotlin
data class ReceiptTemplate(
    val id: String,
    val appLabel: String,
    val signatures: List<Regex>,     // how we know it is this app
    val amount: FieldRule,
    val direction: DirectionRule,
    val payee: FieldRule?,
    val reference: FieldRule?,
    val accountHint: FieldRule?,
    val timestamp: FieldRule?,
)
```

Shipped templates: **Google Pay**, **PhonePe**, **Slice**, **Paytm**, and **Generic** (today's
behaviour, as the last resort). Signature matching is deliberately cheap — `Google Pay`,
`UPI transaction ID`, `slice`, `PhonePe` — and a template only wins if its signature appears.

### 4. Reading, and admitting when it cannot

`TemplateReader.read(snapshot): ReceiptReading` returns which template matched, each field with the
line it came from, and **what it could not find**. The UI shows that honestly: "Amount not found —
share the top of the receipt, where the ₹ figure is" beats a silent failure, which is what the GPay
details pane got last time.

### 5. Correct before saving

The share screen already previews the fields. It gains the ability to **fix one**: tap the amount
and type it, tap the payee and correct it. The receipt is the user's own, standing in front of them
— a two-second correction is far better than a wrong row in the ledger. Nothing is written until
they confirm.

### 6. Dedupe stays as it is

`Capture.duplicateOf` (UPI reference, then account+amount+direction within ±5 min) and
`Capture.manualMatch` (merge into a row typed by hand within 90 minutes) already work and are
tested. A shared receipt for a payment already recorded must not add a second row.

## Tests: fixtures, not screenshots

Unit tests cannot run ML Kit. So: a debug action dumps the **real `OcrSnapshot` as JSON** from a
shared screenshot, and those JSON files become fixtures in `app/src/test/resources/receipts/`.
Tests then run the whole template engine over real recognition output — including the mangled
`NEFO53a…` and the `POWERED E` noise — with no image and no device.

First fixtures to capture: the two receipts already seen (GPay details pane, Slice transfer), plus a
GPay receipt framed from the top, a Slice card spend, and a PhonePe payment.

## Order of work

| Phase | Work | Done when |
| --- | --- | --- |
| 1 | Restore share intake from `sms-capture-v1`: `ShareCaptureActivity`, `ReceiptOcr`, ML Kit, `image/*` + `SEND_MULTIPLE` + PDF, uri from extra/clip/data | Sharing a screenshot opens the app again |
| 2 | `OcrSnapshot` with normalised boxes; debug "dump snapshot as JSON" | A shared receipt writes a fixture file |
| 3 | `FieldRule` engine + `TemplateReader`, pure | Rules run over a fixture in a unit test |
| 4 | Templates for GPay, PhonePe, Slice, Paytm, Generic; fixtures for each | Both real receipts parse correctly |
| 5 | Share screen: matched template, per-field correction, honest "not found" | A wrong reading can be fixed in two taps |
| 6 | Wire dedupe, then verify on the phone with real shares | A re-shared receipt is refused as duplicate |

## What this will not do

- It cannot read what is not in the picture. A cropped screenshot without the amount stays
  unreadable, and the app will say so rather than guess.
- It is not automatic. Every capture costs a share. That is the trade for the three automatic
  routes being closed, and it is the only route where nothing is ever recorded without the user.
- APK grows by ~13 MB for the bundled recogniser, and native code is limited to `arm64-v8a`.
