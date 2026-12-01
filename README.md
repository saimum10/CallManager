# Call Manager

A Android app for managing call recording and per-SIM call forwarding. Requires Android 10 (API 29) or newer.

## Features

**Call recording**
- Record incoming and/or outgoing calls automatically

**Call forwarding**
- Manage forwarding per SIM (dual-SIM supported)

**Radio info / phone info**

## Use

1. Download an release APK from hare **[DOWNLOAD](https://github.com/saimum10/CallManager/releases/tag/v0.2.9)** page and install it
   (`universal` works on every phone;).
2. **Recording tab:** turn on the master switch, allow the permissions,
   then choose Incoming and/or Outgoing.
3. **Forwarding tab:** pick a SIM, choose when to forward, enter the
   number, and switch it on.

Note: recent Android versions restrict access to call audio. On some
phones recordings can come out silent; turning on "Force speakerphone
while recording" often helps.

### Recording with Shizuku (recommended)

A normal app is refused the real call-audio source on Android 10+. With
[Shizuku](https://shizuku.rikka.app/) running, Call Manager records the call
audio from a small helper process that Shizuku starts as the shell user — the
same way Shizuku-based call recorders work.

1. Install and start Shizuku (wireless debugging or root).
2. Open the **Recording** tab → **Shizuku** card → **Allow with Shizuku**.
3. Tap **Grant permissions** (or just turn on the Call Recording switch):
   Shizuku grants the microphone / phone-state / notification permissions and
   exempts the app from battery optimization — no permission dialogs.
4. Make a test call. If Shizuku can't open a call-audio source on your phone,
   the app shows the exact reason and falls back to normal in-app recording.

Shizuku has to be running again after a reboot (unless you use root).

## Low-power mode (experimental)

By default the app keeps a small foreground service (with a notification)
running so the microphone is usable the moment a call starts. **Settings →
Call recording → Low-power mode** removes that. Instead a tiny accessibility
service, **Call Manager call listener**, watches the call state. It subscribes
to no accessibility events and can't read the screen — Android just keeps an
enabled accessibility service alive without a notification, and treats it as a
legitimate background component. When a call rings or is dialed it starts a
short recording session that follows that one call and stops itself afterwards.

1. Turn on Low-power mode — the app opens Accessibility settings.
2. Switch on **Call Manager call listener** (Android 13+, if it's greyed out:
   App info → ⋮ → *Allow restricted settings* first).
3. Come back to the app; the switch is now on.

- Works best with Shizuku connected and the app exempt from battery
  optimization (the Shizuku card does both). The session is started as a plain
  service, so it still runs — without a notification — if Android refuses a
  microphone foreground service from the background. With Shizuku the audio is
  captured outside the app; without it, the in-app microphone may come out
  silent in that case.
- Right after a call starts the app waits up to 3 s for Shizuku to reconnect
  before recording.
- If a call isn't recorded, check `adb logcat -s CallListenerA11y
  CallRecordingService` — it logs when Android refuses the start. Then turn
  low-power mode off to get the always-on behaviour back. If the accessibility
  service gets switched off, the app falls back to always-on on its next launch.

## Permission

|---|---|
| Microphone | Record call audio (required for recording) |
| Phone state | Detect when a call starts and ends (required for recording) |
| Phone calls | Send forwarding codes to your carrier |
| Notifications | Show the recording status notification (optional) |
| Foreground service (microphone) | Keep recording while the app is in the background |
| Modify audio settings | Speakerphone option |
| Shizuku (optional) | Records call audio as the shell user and grants the permissions above |

## License

Apache License 2.0

## Developed by

Saimum & AI — [PROFILE](https://github.com/saimum10)
