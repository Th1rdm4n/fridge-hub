# Fridge Hub — build notes

Kitchen kiosk app, v2.0 primary target Lenovo Chromebook Duet 10.1"
(1920×1200, ChromeOS Android app — the Fire HD 8 proved too small);
Fire HD 8 dropped at v2.1.0 (minSdk 26).
Sideload the APK; no root/unlock needed.

- Package `com.muse.fridgehub`, v2.2.0 (versionCode 7), minSdk 26, targetSdk 34.
- v2.2.0 LEAVE BY drive time: event locations are tappable (Calendar
  day panel + Futsal hero/upcoming) -> dialog with approx drive
  minutes/miles from home and LEAVE BY = start - drive - arrive-early
  buffer (Settings, default 10 min); leave-now/already-started states;
  all-day events show drive only. Geocode via OSM Nominatim
  (identifying UA, viewbox bias from weather lat/lon, 1.1s spacing,
  cached in prefs by hashed normalized key), route via OSRM public
  router (overview=false, cached 30 days). No live traffic, no
  directions. Routing failure -> labeled straight-line estimate.
  Home address in prefs only, sent only to Nominatim on tap, never
  logged. DriveTime.java pure parsers/math; desktop tests 61/61.
- Framework-only Java, programmatic views, no AndroidX, no external libs.
  HTTP via HttpURLConnection, JSON via org.json, iCal parsed by hand.
- Manual pipeline `./build.sh`: aapt → javac (release 8) → d8 `--min-api 26`
  → zipalign → apksigner (debug keystore). Verified + badging checked.
- v2.1.0 modernization: minSdk 26, targetSdk 34 (no more 'older
  version of Android' sideload warning on ChromeOS; Fire HD 8 no
  longer supported, v2.0.0 was last for it). New fridge+calendar
  launcher icon: legacy PNG mipmaps + adaptive icon (the old
  layer-list drawable icon failed to decode in the ChromeOS
  launcher). Settings preserved on upgrade.
- v2.0.0 redesign (Dec 20, 2026, user direction + wall-calendar
  inspiration image): paper/charcoal/vivid-orange palette with orange
  wave accent (WaveView), big readable type. CALENDAR is now a FULL
  MONTH grid : orange weekday chips, red weekend numbers,
  today filled orange, event titles in cells (color-coded, +N more),
  Prev/Next/TODAY nav, tap a day for the side panel with full detail,
  next-month mini calendar. iCal window widened to -45/+120 days.
  WEATHER tab leads with BACKYARD conditions from an Ambient
  Weather station (e.g. WS-2902) (api.ambientweather.net/v1/devices, API key +
  application key pasted in Settings, stored in prefs, never logged;
  temp/feels/dew/humidity/indoor, wind+gust+compass, rain hr/today,
  pressure + trend vs ~30-min-ago reading, UV, solar; 5-min refresh,
  cached + stale warning; Open-Meteo forecast + Steelers below).
  Other tabs restyled to the new palette. Settings adds Ambient keys,
  VIEW ON GITHUB, version footer. Desktop tests tests/TestFridge.java:
  35 checks (month math incl. leap/shift/cells, Ambient parser incl.
  quoted/null/error payloads). On-device visual confirmation pending
  a photo on the Duet. v1.1.2 APK kept as
  `Fridge-Hub-v1.1.2-code4-backup.apk`.
- v1.1.2 fix (Dec 19, 2026, from the owner's 9:00 PM on-device photos —
  Futsal + Calendar tabs, real calendar and Sheet connected and working):
  Fire OS keeps the nav bar visible (black bar at app bottom) despite
  immersive flags, and LAYOUT_HIDE_NAVIGATION | LAYOUT_FULLSCREEN made
  content lay out BEHIND it, clipping the third UPCOMING row (Tue Dec 22
  practice) at rest. Fix: hideSystemBars() helper (HIDE_NAVIGATION |
  FULLSCREEN | IMMERSIVE_STICKY | LAYOUT_STABLE, LAYOUT_* layout-behind
  flags dropped so content insets above a persistent bar) called from
  onCreate/onResume/onWindowFocusChanged; page bottom padding dp(20) ->
  dp(64); Futsal tab compacted modestly (hero title 30->26sp, when
  21->19, location 19->17, countdown 24->21, NEXT UP 18->16, UPCOMING
  20->18, upcoming row padding dp(6)->dp(4), hero vertical padding
  dp(12)->dp(8)) so hero + 3 rows + kit reminder fit the 1280x800 panel
  without scrolling. Calendar tab got only the inset/padding fix.
  v1.1.1 APK kept as `Fridge-Hub-v1.1.1-code3-backup.apk`. On-device
  verification pending the owner's next photo — visual fix NOT yet
  confirmed.
- v1.1.1 fix (Dec 19, 2026, from the owner's on-device photos): ESPN
  schedule scores can arrive as objects {"value":27,"displayValue":"27"}
  instead of strings; optString() dumped raw JSON into the LAST GAME line.
  scoreText() now extracts displayValue/value and handles both forms.
  On-device demo verified Dec 19: all 5 tabs render on the Fire HD 8,
  weather live, Steelers next game correct. v1.1 APK kept as
  `Fridge-Hub-v1.1-code2-backup.apk`.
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

- **CALENDAR** — full month grid + selected-day side panel + next-month
  mini calendar, from up to 3 secret-iCal URLs with labels/colors.
  Refresh 15 min + manual; last-good data kept on fetch failure with a
  stale warning. Demo events until a URL is added.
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
- **WEATHER + SPORTS** — backyard station first (Ambient Weather keys in
  Settings; 5-min refresh, cached), then Open-Meteo forecast (no key) for
  (40.56, -79.76 default; editable): current, today H/L, 5-day.
  Steelers next/last game + record via ESPN. Forecast refresh 30 min.
- **⚙ SETTINGS** — iCal URLs/labels, futsal keywords, lat/lon, Ambient
  Weather API + application keys, keep-on, night dim, Apps Script Web
  App URL + token with CONNECT test / DISCONNECT, EXPORT LOG, GitHub link.

### Ambient Weather keys
ambientweather.net → sign in → Settings (gear) → API Keys → create an
API key and an application key → paste both in Fridge Hub ⚙ → SAVE.
Keys live only in tablet prefs; never commit or screenshot them.

## Setup steps

### 1. Calendar (secret iCal address)
On a computer: Google Calendar → ⚙ Settings → pick a calendar (left sidebar)
→ **Integrate calendar** → copy **"Secret address in iCal format"**.
Paste into Fridge Hub ⚙ (label it, e.g. "Family"). Repeat for a partner's
calendar / a futsal calendar if shared with you. Treat the URL like a
password — anyone with it can read that calendar.

### 2. Shared Google Sheet + Apps Script (Shopping + Dinner)

Plain-text version: `SETUP.txt` (he receives it + `Code.gs`).

1. **Create the Sheet.** Any name, e.g. "Fridge Hub". **Share it with your household
   as Editor** — that's the whole point of the Sheet backend: you, family,
   and the fridge all edit the same lists. Household members just edit the Sheet;
   they never touch the script or the app settings.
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
missing. Anyone typing items into the Shopping tab works too; `x`, `TRUE`,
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
  serialized with LockService; Someone editing the sheet directly in the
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
- `SETUP.txt` — plain-text setup steps handed to the owner with `Code.gs`
- `Fridge-Hub.apk` — signed, verified build (45,771 bytes at v1.1);
  `Fridge-Hub-v1.0-code1-backup.apk` — previous build, kept as backup

## GitHub publishing (standing instruction, Dec 19, 2026)

Public repo https://github.com/Th1rdm4n/fridge-hub (MIT),
local publish copy at ~/workspace/fridge-hub-github/fridge-hub, release per
revision with sideloadable APK attached. Update the repo on every revision
without asking. Publish copy scrubs family demo data (names/school/workplace)
and contains only the placeholder Apps Script TOKEN — never commit real
tokens, secret iCal URLs, keystores, or build artifacts.
