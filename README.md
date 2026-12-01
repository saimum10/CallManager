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
Call recording → Low-power mode** removes that: a manifest-registered
`PHONE_STATE` receiver lets Android wake the app only when a call starts, the
recording service lives for that one call, then stops itself.

- Works best with Shizuku connected and the app exempt from battery
  optimization (the Shizuku card does both). Without them, Android 12+ may
  refuse to start a foreground service / open the mic from the background.
- Right after the app process is started by a call, the app waits up to 3 s
  for Shizuku to reconnect, so the first moments of a call can be missed.
- If a call isn't recorded, check `adb logcat -s CallStateReceiver
  CallRecordingService` — it logs when Android refuses the start. Then turn
  low-power mode off to get the always-on behaviour back.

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
