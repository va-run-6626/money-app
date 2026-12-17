# Battery test: the nudge watcher

`PaymentWatchService` keeps a process awake so the payment nudge arrives about
thirty seconds after a payment app closes. That is the whole point of it and the
whole cost of it, so the cost needs measuring rather than assuming.

## Why the exemption had to come first

The service is useless as a measurement unless Android lets it live. An earlier
attempt to start this test was abandoned because the app was not exempt from
battery optimisation: Nothing OS would have killed the service, which would have
drawn almost nothing and done nothing, and handed back a flattering number for a
feature that was not running.

Checked three ways before starting, all of which must agree:

```
adb shell dumpsys deviceidle whitelist | grep moneytracker   # user,com.moneytracker,<uid>
adb shell cmd appops get com.moneytracker RUN_ANY_IN_BACKGROUND   # allow
adb shell am get-standby-bucket com.moneytracker             # 5 (EXEMPTED)
```

On this phone the setting was **App battery usage → Unrestricted**, behind the
"Allow background usage" switch. "Optimised" is not enough.

## Baseline

| | |
|---|---|
| Started | 17 December 2026, 08:52 IST |
| Device | Nothing Phone (1), Android 15 |
| Battery at start | 53%, on AC |
| Build | `local/phone-build` — the Phase 5 stack merged with the nudge watcher |
| Watcher | Foreground service running, type `SPECIAL_USE` |
| Fast nudges | On |
| Allowlist | `user,com.moneytracker` |
| Battery stats | Reset at the baseline, so the window starts clean |

The phone was charging at the baseline. Drain only means anything once it is off
the charger, so the real window opens then.

## Taking a reading

Wireless debugging drops every few hours on this phone, so it needs a fresh port
each time.

```
adb connect <ip>:<port>
adb shell dumpsys battery | grep level
adb shell dumpsys batterystats --charged com.moneytracker | head -40
adb shell dumpsys activity services com.moneytracker | grep isForeground
```

Three things decide whether the cost is acceptable:

1. **Is the service still alive?** `isForeground=true`. If it died, the figure
   below it is meaningless and the exemption needs checking again.
2. **Money's share of the drain**, against screen-on time. A service that never
   sleeps should still be a small fraction of a day's use.
3. **Did the nudges keep arriving?** A cheap watcher that stopped watching is
   not a cheap watcher.

## What a result means

If the cost is small, the watcher stays on by default. If it is not, the switch
already exists — "Fast nudges (keeps a notification)" in Capture & permissions —
and the honest move is to default it off and say in the UI what turning it on
costs, rather than quietly spending the battery.
