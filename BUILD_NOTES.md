# Fridge Hub — build notes

Kitchen kiosk app for an Amazon Fire HD 8 (2017, 7th Gen, "douglas",
Fire OS / Android 5.1, API 22, 1280×800 landscape). Tier-1 debloat route
(Fire Toolbox) — no root/unlock needed; just sideload the APK.

- Package `com.muse.fridgehub`, v1.1.2 (versionCode 4), minSdk 22, targetSdk 22
  (kept low on purpose: no runtime-permission or traffic-policy surprises
  on the old tablet).
- Framework-only Java, programmatic views, no AndroidX, no external libs.
  HTTP via HttpURLConnection, JSON via org.json, iCal parsed by hand.
- Manual pipeline `./build.sh`: aapt → javac (release 8) → d8 `--min-api 22`
  → zipalign → apksigner (debug keystore). Verified + badging checked.
- v1.1.2 fix (Dec 19, 2026, from on-device photos — Futsal + Calendar
  tabs, real calendar and Sheet connected and working): Fire OS keeps
  the nav bar visible despite immersive flags, and
  LAYOUT_HIDE_NAVIGATION | LAYOUT_FULLSCREEN made content lay out BEHIND
  it, clipping the third UPCOMING row at rest. Fix: hideSystemBars()
  helper (HIDE_NAVIGATION | FULLSCREEN | IMMERSIVE_STICKY |
  LAYOUT_STABLE, layout-behind flags dropped so content insets above a
  persistent bar) called from onCreate/onResume/onWindowFocusChanged;
  page bottom padding dp(20) -> dp(64); Futsal tab compacted modestly
  (hero title 30->26sp, smaller when/location/countdown, upcoming row
  padding dp(6)->dp(4)) so hero + 3 rows + kit reminder fit the
  1280x800 panel without scrolling. On-device visual verification
  pending.
- v1.1.1 fix (Dec 19, 2026, from on-device photos): ESPN schedule scores
  can arrive as objects {"value":27,"displayValue":"27"} instead of
  strings; optString() dumped raw JSON into the LAST GAME line.
  scoreText() now extracts displayValue/value and handles both forms.
  On-device demo verified Dec 19: all 5 tabs render on the Fire HD 8,
  weather live, next game correct.
- v1.1 change: Shopping/Dinner sync backend swapped from the v1.0 Google
  sign-in flow (Cloud project + weekly reconnect in Testing mode) to a Google
  Apps Script web app bound to the shared Sheet (`apps-script/Code.gs`).
  Tablet holds only the /exec URL + a secret token; nothing expires.
  v1.0 APK kept as `Fridge-Hub-v1.0-code1-backup.apk`.
- Style: cream/light base with retro-70s sunset accents (same palette as
  AD5X Monitor). Cream chosen over dark because a fridge screen is read in
  bright kitchen light at arm's length — dark UI washes out and reflects;
  cream + chocolate text stays legible. Big type, 56dp tab targets,
  landscape, immersive kiosk feel, keep-screen-on toggle, night dim
  10 PM–6 AM (window brightness).

## Tabs

- **CALENDAR** — Today agenda (big) + next 7 days, from up to 3 secret-iCal
  URLs with labels/colors. Refresh 15 min + manual; last-good data kept on
  fetch failure with a stale warning. Demo events until a URL is added.
- **FUTSAL** — same events filtered by keywords (default
  `futsal, dragons, soccer`, editable), next-up countdown card,
  upcoming list with location/court.
- **DINNER** — Mon–Sun grid, tap a day to edit. Local storage; syncs to the
  shared Sheet's "Dinner" tab via the Apps Script when connected.
- **SHOPPING** — shared Sheet's "Shopping" tab via the Apps Script: tap to
  check off (writes back, script verifies the row still holds that item),
  add item (append, added-by "Fridge"), clear checked (script deletes
  checked rows, keeps unchecked). Local-only list + banner when not
  connected. Polls every ~3 min while the tab is visible; cached list + stale banner
  if the Sheet can't be reached.
- **WEATHER + SPORTS** — Open-Meteo (no key) for New Kensington, PA
  (40.56, -79.76; editable): current, today H/L, 5-day. Steelers next/last
  game + record via ESPN's public scoreboard API. Refresh 30 min, cached.
- **⚙ SETTINGS** — iCal URLs/labels, futsal keywords, lat/lon, keep-on,
  night dim, Apps Script Web App URL + token with CONNECT test / DISCONNECT,
  EXPORT LOG (share sheet) for debugging.

## Setup steps

### 1. Calendar (secret iCal address)
On a computer: Google Calendar → ⚙ Settings → pick a calendar (left sidebar)
→ **Integrate calendar** → copy **"Secret address in iCal format"**.
Paste into Fridge Hub ⚙ (label it, e.g. "Family"). Repeat for other
calendar / a futsal calendar if shared with you. Treat the URL like a
password — anyone with it can read that calendar.

### 2. Shared Google Sheet + Apps Script (Shopping + Dinner)

Plain-text version: `SETUP.txt` (ship it with `Code.gs`).

1. **Create the Sheet.** Any name, e.g. "Fridge Hub". **Share it with your household
   as Editor** — that's the whole point of the Sheet backend: you, your household,
   and the fridge all edit the same lists. They just edit the Sheet;
   she never touches the script or the app settings.
2. **Add the script.** In the sheet: **Extensions → Apps Script**. Delete
   the sample code, paste the entire contents of `apps-script/Code.gs`,
   and set the `TOKEN` constant at the top to your own secret word
   (one word, no spaces). Save.
3. **Deploy as a Web app.** **Deploy → New deployment** → gear → **Web
   app** → **Execute as: Me**, **Who has access: Anyone** → Deploy →
   authorize (pick your account; "Google hasn't verified this app" →
   Advanced → Go to … (unsafe) → Allow — normal for your own script) →
   copy the **/exec URL**.
4. **Connect the tablet.** Fridge Hub ⚙ → SHARED GOOGLE SHEET: paste the
   /exec URL + the same token → **CONNECT**. It tests with a real read
   and reports success (with shopping item count) or the plain reason it
   failed. DISCONNECT forgets the token (keeps the URL).

The script auto-creates the **Shopping** tab (A=item, B=done TRUE/FALSE,
C=added-by) and **Dinner** tab (A=day Mon..Sun, B=menu) with headers if
missing. typing items into the Shopping tab works too; `x`, `TRUE`,
or a ticked checkbox in column B means done.

Notes:
- **The token is the only gate.** Anyone with both the /exec URL and the
  token can read/change the shopping list and dinner menu (nothing else
  in the account). Keep both private; don't post screenshots of Settings.
- **After editing Code.gs, redeploy as a new version** or the live web app
  keeps running the old code: Deploy → Manage deployments → pencil →
  Version: New version → Deploy. That keeps the same /exec URL. A brand
  new deployment gives a new URL that must be pasted into the app again.
- All actions are GET-with-query-params by design: Apps Script answers
  with a 302 redirect that breaks POST bodies on old Android. Mutations
  run under LockService so fridge polls and taps can't race each other.
- No expiry and no reconnect ritual: the script runs as the sheet owner,
  so as long as the deployment exists, the tablet just works.

## Known limits

- **iCal RRULE subset:** FREQ=DAILY/WEEKLY/MONTHLY/YEARLY, INTERVAL,
  COUNT, UNTIL, weekly BYDAY, EXDATE. Not handled: BYSETPOS, ordinal
  BYDAY (2TU), RECURRENCE-ID single-occurrence overrides (a moved
  instance of a recurring event may show at its original time), RDATE.
  Timezones: TZID (incl. America/New_York), UTC `Z`, floating local,
  all-day DATE. Verified by desktop parser test (weekly practice +
  EXDATE, daily COUNT, UTC game, all-day holiday).
- **ESPN API is unofficial/undocumented** — may change or rate-limit;
  app shows "Unavailable" and keeps last cached result instead of crashing.
- **Open-Meteo** free tier is rate-limited per IP; on home Wi-Fi it's fine.
- **TLS on API 22:** TLS 1.2 is supported; very old cipher suites could
  theoretically fail against some hosts. Google/ESPN/Open-Meteo should be
  fine; if a fetch fails, EXPORT LOG shows the error.
- **Clear checked** runs in the script: reads the list, clears A2:C…,
  writes back unchecked rows (added-by preserved). Script calls are
  serialized with LockService; someone editing the sheet directly in the
  same second is still last-write-wins — fine for a grocery list.
- **Apps Script quotas:** a family fridge polling every ~3 min is nowhere
  near Apps Script's daily web-app execution limits. If Google ever
  changes the "Anyone" web-app model, sync breaks loudly (CONNECT test /
  stale banner), local lists keep working.
- Battery: always-plugged tablets can swell batteries over time. Check
  periodically; retire immediately if the case bulges.

## Files

- `app/src/main/java/com/muse/fridgehub/MainActivity.java` — UI + tabs
- `ICal.java` — parser/recurrence; `GoogleSheets.java` — Apps Script web-app
  client (URL + token, GET actions); `Http.java`, `Logg.java`, `Retro.java`
  — helpers
- `apps-script/Code.gs` — bound-script backend pasted into the Sheet
  (token check, auto-create tabs, get/add/toggle/clear/dinner as JSON)
- `SETUP.txt` — plain-text setup steps shipped with the app with `Code.gs`
- `Fridge-Hub.apk` — signed, verified build (45,771 bytes at v1.1);
  `Fridge-Hub-v1.0-code1-backup.apk` — previous build, kept as backup
