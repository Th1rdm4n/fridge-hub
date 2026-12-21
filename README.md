# Fridge Hub

A kitchen kiosk app that turns a tablet (Lenovo Chromebook Duet 10.1"
primary; Android 8.0+ / ChromeOS — Fire HD 8 dropped in v2.1.0, use v2.0.0 there) into a fridge-mounted
family hub: full-month calendar, kids' soccer/futsal schedule, weekly
dinner menu, shared shopping list, backyard weather-station conditions,
forecast, and sports scores. Big type, big touch targets, readable
across the kitchen — clean paper/charcoal wall-calendar styling with
vivid orange accents, night dimming (10 PM–6 AM).

No root needed. like, then sideload the APK from the Releases page.

## Tabs

- **Calendar** — full month grid (orange weekday chips, red weekends,
  today highlighted, event titles in cells), tap a day for details in
  the side panel, next-month mini calendar. From up to 3 Google Calendar
  "secret address in iCal format" feeds (labels/colors, 15-min refresh,
  cached with a stale warning when offline). Demo events until configured.
  Event locations are tappable: approx drive time from home plus a
  LEAVE BY time (start − drive − arrive-early buffer), via OpenStreetMap
  Nominatim + OSRM, cached on-device; no directions, no live traffic.
  Set your home address in Settings → Drive Time / Leave By.
- **Keegan's Work** — calendar events filtered by keywords (default
  `Keegan, Walmart`, editable in Settings), next-shift card with
  countdown (or ON SHIFT NOW), upcoming shifts, this week's shift
  count + hours, and a mini month grid: tap a day, spin start/end
  time wheels, and the shift is written to Google Calendar through
  the Apps Script (iCal feeds are read-only), inviting a guest
  (email from Settings, stored only on the tablet) so it shows on
  their phone too. Tap a shift to delete it. A local pending list
  shows new shifts immediately while the iCal feed catches up.
- **Futsal** — the same calendar data filtered by keywords (default
  `futsal, dragons, soccer`, editable), next-game countdown card,
  upcoming games with court/location.
- **Dinner** — Mon–Sun menu grid (persistent slots — no Monday
  auto-clear; CLEAR WEEK button for a fresh start); each day holds a
  list of dishes (stacked) plus optional cooking notes under them,
  with EDIT and NOTES pill buttons per day.
  A dish planned from Recipe Box shows a book marker + underline;
  tapping its name opens that exact recipe in Recipe Box, and planning
  onto a day that already has dishes adds to it instead of replacing.
  OPEN RECIPE BOX button launches the companion Recipe Box app (which has
  a FRIDGE HUB button back) — pull the tablet off the fridge and cook
  from the card. In the shared Sheet, column B is the readable menu
  (names joined " + ", editable by hand — links follow dish names);
  column C holds the machine-readable entries JSON; column D holds
  the day's cooking notes.
- **Shopping** — shared list, tap to check off, add items from the fridge.
- **Weather + Sports** — backyard conditions from your own Ambient
  Weather station (free API + application keys from ambientweather.net,
  pasted in Settings; temp/feels-like, wind/gust, rain, pressure trend,
  UV/solar, indoor), then Open-Meteo forecast (no key) and NFL
  next/last game via ESPN's public scoreboard API.

## How sync works (no Google Cloud project)

Dinner and Shopping sync through a **shared Google Sheet** plus a small
**Google Apps Script** web app bound to that sheet (`apps-script/Code.gs`).
No OAuth client, no sign-in on the tablet, nothing expires. Anyone you
share the sheet with as Editor can edit the lists from their phone; the
fridge reads and writes the same tabs.

The Apps Script URL + a secret token you choose are the only gate —
keep both private. Anyone holding both can read/change the shopping
list and dinner menu, and add/delete shift events on the target
calendar (nothing else in your account).

## Setup

1. **Install** `Fridge-Hub.apk` from Releases (Chromebook: sideload via ADB in the Linux container)
   (allow installs from unknown sources; landscape, keep plugged in).
2. **Calendar:** on a computer, Google Calendar → Settings → your
   calendar → Integrate calendar → copy the "Secret address in iCal
   format" → paste into the app's Settings. Repeat for up to 3 calendars.
   Treat secret iCal URLs like passwords.
3. **Sheet sync + shift entry:** follow `SETUP.txt` (includes the
   one-time v2.4.0 Code.gs redeploy + Calendar permission for
   Keegan shift entry) — create a Sheet, share it with
   your household as Editor, paste `apps-script/Code.gs` into
   Extensions → Apps Script, set your `TOKEN`, deploy as a web app
   (Execute as Me, access Anyone), then paste the `/exec` URL + token
   into the app's Settings and tap CONNECT. Shopping/Dinner tabs are
   created automatically.
4. **Every other family device (QR setup, v2.8.0):** on the connected
   device, Settings → SHARED GOOGLE SHEET → **SHARE SETUP** shows a QR
   + copyable setup code; on the new device (Fridge Hub or Recipe Box)
   **IMPORT SETUP** scans or pastes it, then fills, tests, and saves —
   no retyping the URL/token. ⚠ The QR/code is password-equivalent
   (it contains the URL + token): family only, never post it. On a
   Chromebook Duet the camera is awkward to aim, so paste is the easy
   path there; scanning works best from a phone. Full new-family
   template in `SETUP.txt`.

## Screenshots

_Coming soon — photos of the hub on the fridge._

## Building

Framework-only Java, programmatic views, no AndroidX (hand-rolled
HTTP, JSON, and iCal parsing), plus one bundled library: ZXing core
3.5.3 (`libs/zxing-core-3.5.3.jar`, Apache 2.0 — see
`THIRD_PARTY_NOTICES.md`) for QR setup codes. Manual build-tools
pipeline, no Gradle:

```sh
./build.sh   # aapt -> javac -> d8 (min-api 26) -> zipalign -> apksigner
```

Requires Android SDK build-tools 34 + platform android-34, and a debug
keystore at `~/.android/debug.keystore`. See `BUILD_NOTES.md` for design
notes and known limits (iCal recurrence subset, unofficial ESPN API,
always-plugged battery swelling warning).

## Status

v2.8.0. Built and signed (manual pipeline, apksigner + badging verified);
on-device confirmation of each revision happens on the fridge tablet.
Desktop tests: 268 Java checks + 70 Apps Script checks (mocked Sheets).

## License

MIT — see `LICENSE`. Bundled ZXing core is Apache License 2.0 — see
`THIRD_PARTY_NOTICES.md`.
