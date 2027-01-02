# 0057. Touch vibration: one place plays it, with a few effects of our own

- Status: accepted (2026-12-31, owner decision after feeling samples on a Galaxy S24 Ultra)
- Concerns `core:ui` (`haptics`), every feature that vibrates, the app's permissions, `docs/DESIGN_SYSTEM.md` §5 and
  `REQUIREMENTS.md` §7

## Context

The app vibrated through Compose's `LocalHapticFeedback` alone: a small set of effects that Android draws. Three things
were wrong with that.

- **Too alike.** On the S24 Ultra a segment tick, a frequent tick and a moved text handle are one and the same effect,
  and so are a switch turned on and off. A tick that is really fainter, for many steps under a finger, does not exist.
- **Silent where it matters.** Swipes played `TextHandleMove`, which standard Android has off by default and Android 8.0
  does not have at all.
- **No one place.** Each dialog, menu and sheet is a composition of its own and sets `LocalHapticFeedback` back to its
  window's (Compose UI 1.12.1). What the app provides at its top does not reach them, so vibration could not be switched
  off either.

The design system said "no raw `Vibrator` patterns", and the requirements "no custom vibration patterns > 50 ms".

## Decision

1. **The rule.** Vibrate when the finger chooses, confirms, holds or crosses a line. Stay silent when a tap only opens a
   page. `docs/DESIGN_SYSTEM.md` §5 lists which effect goes where, and what is silent on purpose.
2. **One player.** `core:ui`'s `AppHaptics`, through a composition local of our own, `LocalAppHaptics`, which reaches
   dialogs, menus and sheets. Features name what happened (`AppHapticEffect.Threshold`), never a pattern.
3. **Android's standard effects stay the rule**, so the app feels like the rest of the phone: `SegmentTick`, `ToggleOn`,
   `ToggleOff`, `Confirm`, `Reject`, `LongPress`, `KeyboardTap`.
4. **Effects of our own only where the standard ones say too little**, each a single built-in pulse of the motor at a
   strength of its own:

   | Effect | When | The phone's pulse | Else |
   |---|---|---|---|
   | `Step` | many small steps under a finger | `LOW_TICK` at 0.3 | `SegmentFrequentTick` |
   | `Threshold` | a swipe or pull passes its line | `CLICK` at 0.7 | `GestureThresholdActivate` |
   | `Pull` | a pull on its way to its line | `LOW_TICK` from 0.2 to 0.5 | nothing |
   | `Landing` | a moved row is put down | `LOW_TICK` at 1.0 | `SegmentTick` |
   | `Heartbeat` | the user's own big heart starts its effect | `CLICK` at 1.0 and 0.5 in turn | one `Confirm` at the first beat |

5. **Only on phones that can.** Android 12 or later, a motor whose strength can be controlled, and each pulse supported
   with a length above 0 ms, as some phones list pulses that they don't have with a length of 0. The phone is asked
   once, when the first effect needs it and not as the app starts. Every other phone plays the standard effect.
6. **As touch feedback.** `VibrationAttributes.USAGE_TOUCH` from Android 13, `USAGE_ASSISTANCE_SONIFICATION` before, so
   the phone's own setting decides how strong it is, or that it is off.
7. **No rattle.** Two `Threshold` are at least 100 ms apart and two `Pull` at least 60 ms.
8. **One switch.** Settings → Appearance → "Touch vibration", on by default, on or off only: how strong is the phone's
   setting. `AppHaptics` asks it as it plays. It also takes the place of Compose's `LocalHapticFeedback`, in the app's
   window, in every sheet, and in each dialog or menu with a text field or a long press (`WindowHaptics`), so Compose's
   own long press and text selection follow it.
9. **The `VIBRATE` permission**, in `core:ui`'s manifest, approved by the owner. It is a normal permission: Android
   grants it at install and asks nobody.

## Consequences

- The two rules above are replaced. Still forbidden: a pattern or a `Vibrator` outside `core:ui`'s `haptics`, and a
  strength or pulse named in a feature.
- What plays differs between phones, by design. A test can only say what was asked for; how it feels needs a phone.
- Not taken: envelope effects (Android 16), which the S24 Ultra does not support, and Android's predefined effects,
  which the phones already use for the standard ones.
- Incoming calls and notifications vibrate through Android's notification channels, as before, and are not touched.
