# SOS Ring

**Make calls and messages from VIP contacts audible even in Silent / Vibrate / Do Not Disturb mode.**

SOS Ring is a FOSS Android app that overrides Silent, Vibrate, and Do Not Disturb (which you can instead choose to respect) when you receive a call or supported direct message from a whitelisted VIP contact. After the alert ends, your phone is restored to its exact previous state.

Available on F-Droid.

## Why?

Android 14+ removed per-contact DND exceptions, and there is no built-in way to let specific contacts bypass silent mode. Google restricts `READ_CALL_LOG` on the Play Store, so this kind of app cannot be published there.

SOS Ring solves this with a foreground service that monitors incoming calls and, when a VIP contact calls, plays the ringtone via the ALARM audio stream (the one stream that bypasses DND on every device).

## Features

- Pick VIP contacts from the phonebook or enter them manually; select any or all numbers when a contact has more than one
- Audible alerts for direct WhatsApp, SMS/RCS (the phone's default SMS app: Google Messages, /e/OS Message, Fossify, QKSMS and others), and Telegram conversations from paired VIP contacts
- Separate controls for calls (25-100%) and messages (on/off, 5-100%, Android default sound or the sound assigned to the VIP contact)
- Optional progressive volume for calls: the ringtone starts quietly and rises from a start to an end level (default 10% to 80%, both adjustable) in 10 seconds, while vibration starts right away
- **Silence / Resume** action in the VIP call notification; the ringtone also silences automatically when Android exposes the volume-key change
- Choose to sound from the first call or only from the second call within 3, 5, or 10 minutes, with exceptions for individual VIP numbers
- Optional volume doubling on subsequent calls when the configured call volume is below 50%, up to 100% (instant volume only)
- Optionally ring for **every phonebook contact while the phone is set to vibrate**, so unknown numbers only vibrate (off by default; see below)
- Works in **Silent**, **Vibrate**, AND **Do Not Disturb** mode
- Optionally **respect Do Not Disturb** while still overriding Silent and Vibrate (off by default; see below)
- Full state restore after each alert (ringer mode, all volumes including alarm, DND)
- Temporary mute timer (1-12 hours) and Quiet Hours apply to both calls and messages
- Survives reboots (auto-start), restarts by itself when Android kills it, and still rings for a VIP call that arrives while it is not running
- Minimal battery usage (event-driven, no polling)
- Dark mode (follows system), English and Italian
- No ads, no analytics, no tracking
- **Optional peer-to-peer location sharing and live tracking** (see below)

## Respecting Do Not Disturb

Open **Settings → Do Not Disturb** and turn on **Respect Do Not Disturb**. It is off by default. While Do Not Disturb is on, VIP calls and message alerts then stay silent, emergencies included, also when a schedule turned it on. With Do Not Disturb off, SOS Ring still overrides Silent, Vibrate and a muted ring volume.

## Repeated VIP calls

Open **Settings → When to sound for VIP calls**, or tap the call-mode summary on Home. The default remains **From the first call**; the alternative starts overriding the phone's sound settings from the **second call from the same VIP number** within 3, 5 (default), or 10 minutes. The first call keeps the phone's normal sound settings. Each VIP's menu can inherit the general rule or override it.

Only separate incoming cellular calls count, not WhatsApp/Telegram calls or messages. The window starts with the first call and does not slide. An unanswered or rejected call counts; answering resets that number's sequence. Pausing monitoring, Quiet Hours, disabling monitoring, or changing call settings resets pending sequences. Overlapping calls/call waiting do not create additional attempts.

**Double the volume on subsequent calls** is optional and off by default. It applies only when the configured base call volume is below 50%. For example, a 25% base becomes **25% → 50% → 100%**, starting with the first call allowed to sound (the second actual call in second-call mode). This changes volume between calls, not gradually during one call. The original alarm volume is restored after each call. At a base of 50% or higher, the existing volume behavior is unchanged.

Messages retain their separate settings and never advance the call counter. Their sound override is suppressed while a cellular call is ringing or ongoing.

Pending call sequences are stored locally as hashed VIP-number identifiers, monotonic start times and capped counts. They are only valid for the selected window, are not included in configuration exports, and do not survive reboot. If the app restarts during a call whose outcome is unknown, that sequence is discarded conservatively.

## Ringing for phonebook contacts

Open **Settings → Phonebook contacts** and turn on **Ring for phonebook contacts too**. It is off by default. The phone's own mode then decides who can be heard:

| Phone set to | VIP | Saved contact | Unknown number |
|---|---|---|---|
| Ring | rings | rings | rings |
| Vibrate | rings | rings | vibrates |
| Silent or Do Not Disturb | rings | does not ring | does not ring |

With **Respect Do Not Disturb** on, VIPs do not ring either while Do Not Disturb is on. Saved contacts ring from the first call, with the same sound and volume as VIP calls. A VIP who is also in the phonebook keeps the VIP rules. Pausing monitoring and Quiet Hours apply here too. Hidden numbers never ring, and only cellular calls count, not calls made with WhatsApp or other apps. The caller is looked up in the phonebook on the phone; nothing is stored or sent.

## Location sharing (optional, peer-to-peer)

Entirely optional and off by default. It uses **UnifiedPush** as the transport, so there is **no SOS Ring server**: you pick a UnifiedPush distributor app (for example [ntfy](https://f-droid.org/packages/io.heckel.ntfy/)), and it relays only encrypted data.

- **End-to-end encrypted** with Web Push encryption (RFC 8291); the distributor never sees your location
- Each message is **signed** with a per-device key in the Android Keystore so the recipient can verify the sender
- Peers **pair explicitly via QR code**; sharing is off by default, per contact
- **Position on request** opens on a map inside the app, with its age and accuracy and an **Update position** button; when the other phone has a recent position it answers with that first, then with the exact one
- **Live tracking** streams positions for a chosen duration and shows the path on the same map; you can switch between 5, 10 and 30 seconds while it runs. The path is saved locally on the requester's device only
- **Choose the map**: OpenStreetMap by default, or Esri satellite and streets with your own free ArcGIS API key, or any tile or MapLibre style address over HTTPS. The key is stored encrypted on the phone and left out of backups
- The **live map** shows duration, distance, average speed and speed over the last minute (with GPS jitter filtering), an accuracy circle around the latest position, and a button to open that position in your maps app

## Permissions

| Permission | Why |
|---|---|
| `READ_PHONE_STATE` | Detect incoming calls |
| `READ_CALL_LOG` | Get the caller's number |
| `READ_CONTACTS` | Pick VIP contacts from the phonebook; if you turn it on, recognise saved contacts so they ring in vibrate mode |
| Notification access | Identify paired direct conversations from WhatsApp, the SMS app, and Telegram; message text is processed transiently and never stored |
| `ACCESS_NOTIFICATION_POLICY` | Override Do Not Disturb |
| `MODIFY_AUDIO_SETTINGS` | Change ringer mode and volume |
| `FOREGROUND_SERVICE` (+ `LOCATION`, `SPECIAL_USE`) | Keep the monitoring service alive; foreground type during live sharing |
| `VIBRATE` | Force vibration during VIP calls |
| `POST_NOTIFICATIONS` | Persistent service notification (Android 13+) |
| `INTERNET` | Optional peer-to-peer location sharing |
| `ACCESS_FINE_LOCATION` / `ACCESS_BACKGROUND_LOCATION` | Optional location sharing with VIP contacts |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Asked only when you tap **Fix** on the Home warning, so battery optimization does not stop call monitoring |

VIP message alerts are optional. Conversation identifiers are stored only as hashes, together with technical deduplication fingerprints. SOS Ring does not store notification message text, contact names, or phone numbers extracted from notifications.

## Building

```bash
./gradlew assembleFdroidRelease
```

The APK is produced at `app/build/outputs/apk/fdroid/release/app-fdroid-release.apk`.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).
