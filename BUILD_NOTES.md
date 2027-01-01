# Fridge Hub — build notes

Kitchen kiosk app, v2.0 primary target Lenovo Chromebook Duet 10.1"
(1920×1200, ChromeOS Android app — Kelly found the Fire HD 8 too small);
Fire HD 8 dropped at v2.1.0 (minSdk 26).
Sideload the APK; no root/unlock needed.

- Package `com.muse.fridgehub`, v2.17.1 (versionCode 59), minSdk 26, targetSdk 34.
- v2.17.1 (Jan 1, 2027, patch on v2.17.0 from Matthew's
  on-device photos of the MEAT COOK page mid-cook): three
  fixes, all on the MEAT COOK page; nothing else touched.
  (1) SHAFT TIPS NOW FOUND: ChefIq's discovery required
  tip entity ids to contain "chef_iq", but Matthew's real
  tip sensors are named from the device id —
  sensor.cq60_e676_probe_tip_1..3_temperature — so the
  page showed dashes + the enable-in-HA hint while the
  sensors were enabled and reporting. Discovery now
  accepts any sensor id ending in
  "_probe_tip_<n>_temperature" (new ChefIq.tipNumber,
  sanity-bounded 1..8, duplicates first-wins); the base
  food/ambient/battery ids are unchanged. Readings.tips
  is now a List<ChefIq.Tip> (num + value) instead of a
  fixed Double[4]; tipsPresent (which gates the hint in
  MainActivity) is true whenever any tip is discovered,
  so the hint shows only in the genuine zero-tip case.
  (2) DIAGRAM MATCHES THE HARDWARE (Matthew's
  correction): his CQ60 has exactly 3 tip sensors — the
  "1–4" came from HA's generic integration docs and is
  wrong for this probe. ProbeView now generates its
  shaft callouts from the discovered tips only, labeled
  TIP <n> (not SHAFT n), tip 1 nearest the point, odd
  below / even above as in the mockup, and segments the
  shaft into one zone per discovered tip (3 zones for
  his probe; a future 4-tip probe appears automatically).
  Zero tips discovered: no TIP callouts, generic
  5-segment shaft, hint line as before. The point TIP
  (food temp) callout, AMBIENT, the big FOOD TEMP
  readout and the battery chip are unchanged.
  (3) SAFE-TEMPS TABLE LAYOUT (Matthew's photo: Beef's
  "Medium" broke mid-word as "Med / ium", "Med well /
  Well" ragged, Lamb's "Well 160" clipped, REST values
  clipped at the card's right edge, the USDA footer cut
  off at the bottom): each temp line is now ONE TextView
  (new MainActivity.tempLine) — segment pairs joined with
  non-breaking spaces inside a segment and breakable
  spaces only around the " · " separators, numbers
  orange-dark bold via spans — so a line can only wrap
  between segments, never mid-word, and no segment can
  be clipped off the row. Name column 150dp -> 128dp,
  REST 74dp -> 62dp, temp text 16sp -> 15sp, so TEMP
  gets the width; and the whole right column now lives
  in a ScrollView inside the panel, so the footer note
  can never be cut off (it fits unscrolled at Duet
  size; the scroll is the guarantee). Table CONTENT is
  unchanged — same meats, temperatures, rest times and
  note wording; layout only. The hint text now says
  "the TIP readings along the shaft" instead of naming
  SHAFT 1–4. Tests: TestFridge 646 passed / 1 failed
  (the same pre-existing date-expired NWS fixture
  failure as v2.16.1–v2.17.0; new checks cover the
  cq60_e676 ids, the 3-tip payload mapping + count,
  tipNumber, and the migrated list API) + Code.gs
  70/70. Manual pipeline, apksigner OK, badging
  2.17.1/code59, APK 23,487,593 bytes, SHA-256
  fd4ad9ff3c31a21121d51c409e7c7517c9e3ed873ee71e9ae54423d5279e4e53.
  NOT on-device confirmed.
- v2.17.0 (Jan 1, 2027, Matthew approved the build in the
  main chat after seeing mockups): two work items.
  (1) NEW: MEAT COOK page for the Chef iQ CQ60 probe, after
  the approved mockups (~/workspace/fridge-hub-meat-mockup/).
  A steak-and-thermometer button (new MeatIconView: ice steak
  outline, orange thermometer, dark rounded square) sits in
  the Duet header on the DINNER + SHOPPING page only,
  immediately left of the analog clock; its orange corner
  dot lights when the probe is reporting (a throttled 30s
  single-entity fetch of the food sensor, fridge-stats
  pattern). Pressing it opens MEAT COOK as a sub-page of
  DINNER (same shell, tab bar + ticker, DINNER tab stays
  selected; any tab tap leaves). The page polls HA
  GET /api/states every 10s while shown (tick stops itself
  when the page's views detach) and renders: a probe diagram
  (new ProbeView — pointed tip, 5-segment silver shaft,
  black handle) with live callouts TIP (food temp), SHAFT
  1-4, AMBIENT; a battery chip; a big food-temp readout +
  ambient; and a static SAFE COOKING TEMPERATURES table
  (beef/poultry/pork/ground/lamb/fish with rest times) plus
  a USDA-minimums + ~5° carryover note. Per Matthew's
  explicit instruction there is NO dish name, NO pull
  target and NO progress bar — the page is a generic live
  display + reference. Pure logic in new ChefIq.java (no
  Android deps, hand-rolled payload extraction in the
  ShiftEntry style): the three known sensors by entity id;
  the shaft-tip sensors are discovered at runtime (entity
  ids containing "chef_iq" and "_tip", sorted by trailing
  number -> SHAFT 1..4) because they are disabled by
  default in Matthew's HA and their ids are unknown; when
  none are discovered the shaft callouts show "—" and the
  page shows one subtle hint line about enabling the Probe
  tip sensors in HA. °C units convert to °F. The handle
  number comes from the food sensor's friendly_name only
  when it ends in a lone digit ("Chef iQ Probe 3"), so a
  serial-like name can never print on the handle. Probe
  asleep on its dock ("unavailable" everywhere) renders as
  a calm "Probe not reporting" line, HA-unreachable as a
  plain note — never an error dialog.
  (2) BUG FIX, the parked Dec 28 item: text-entry dialogs
  (NOTES editor, dinner EDIT, Add Shift, Calendar Add
  Event, Import Setup) are now anchored to the TOP of the
  screen. FridgeDialog.show() walks the card tree; a dialog
  containing an EditText gets window gravity TOP +
  CENTER_HORIZONTAL with a 14dp top offset, so the keyboard
  opens underneath and the dialog never moves. Non-text
  dialogs (confirmations, info, pickers) stay centred,
  untouched. The v2.16.2/v2.16.3 behaviour is otherwise
  kept exactly (always-flexible ScrollView body, visible-
  frame height cap, pinned title/buttons, overshoot
  guard); gravity survives resize() because setLayout only
  rewrites width/height. HA side untouched (Ha.java
  unmodified), no other theme/layout changes. Tests:
  TestFridge 644 passed / 1 failed (the same pre-existing
  date-expired NWS fixture failure as v2.16.1-v2.16.3; 17
  new ChefIq checks) + Code.gs 70/70. Manual pipeline,
  apksigner OK, badging 2.17.0/code58, APK 23,483,497
  bytes, SHA-256
  5af4c778943ea565ae1fe8a011daffb51d658ffbc4a97dfa9dc520fa1d2a589b.
  NOT on-device confirmed.
- v2.16.3 two small fixes (Dec 28, 2026, from Matthew's
  evening run-through of the fridge-mounted Duet; he approved
  the build explicitly in the main chat after the security
  check paused the first attempt):
  (1) HA DEFAULT URL: the compiled-in ha_url default was
  still http://10.0.0.156 in MainActivity.haBaseUrl() and
  Ha.java — HA has lived at 10.0.0.158 since the Dec 24
  router factory reset (reserved-IP log), so any install
  relying on the default silently lost the fridge-stats
  line (it hides when its fetch yields nothing) and the
  HA side. Default now .158 in both files (getString
  default + null fallback, 4 lines). The .156 values in
  tests/TestFridge.java are HA-config round-trip fixture
  samples, not defaults — untouched. (Matthew's Duet itself
  already had .158 typed into Settings; its Dec 28 outage
  was the ChromeOS Android container's wedged LAN path
  after the router reset — a Duet reboot restored it. This
  change is for fresh installs and correctness.)
  (2) DIALOG SCROLL GUARD: v2.16.2's visible-frame listener
  fires on every frame change during the IME slide-up and
  posted a non-immediate requestRectangleOnScreen each
  time; the animated "minimal" scrolls accumulated past
  the final geometry and the dinner form could come to
  rest scrolled past its description (Sunday-dinner photo,
  Dec 28 — description and "not planned yet" line scrolled
  off above the input; Cancel/Save stayed reachable, so
  cosmetic, not the old can't-save bug). The listener now
  scrolls only when the focused field's on-screen rect is
  actually clipped by the visible frame, and scrolls with
  immediate=true so it can't fight the resize. Pinned
  title + Cancel/Save behavior exactly as v2.16.2.
  NO sports change (feed, parser and badge logic verified
  healthy against the live ESPN endpoints — the OFFSEASON
  cards in his Dec 28 photo were the blank startup state
  before the first fetch landed after the reinstall), no
  theme/layout changes, HA side untouched beyond the
  default URL. Tests: TestFridge 627/628 (same pre-existing
  date-expired NWS fixture failure as v2.16.1/v2.16.2) +
  Code.gs 70/70. Manual pipeline, apksigner OK, badging
  2.16.3/code57, APK 23,475,305 bytes, SHA-256
  609347f54810bee3f49f9b6820e7b65f77afde2e0f928e919d9337d414ab6d76.
  NOT on-device confirmed.
- v2.16.2 dialog keyboard fix (Dec 28, 2026, Matthew's on-device
  photos of the DINNER + SHOPPING "Monday dinner" editor: with
  the on-screen keyboard up, the dialog's Cancel/Save row was
  unreachable — "Can't save"). ROOT CAUSE in the shared
  FridgeDialog: the window is explicitly sized ONCE at show()
  (keyboard down, size-to-content capped at 92% of screen
  height), and the body only became the flexible weighted
  region when content exceeded that cap at show time. The
  dinner form fits under the cap, so when the IME shrank the
  visible frame, the card's fixed title + wrap-content body
  (ScrollView measuring its full form) + button row kept
  their measured heights, overflowed the card's bottom, and
  the card's clipping cut the button row off below the
  visible area; the ScrollView scrolled to the focused field
  (input visible in the photo) but the buttons live outside
  it. FIX, all in FridgeDialog: (1) a ScrollView body is now
  ALWAYS the weighted flexible region, so any height loss is
  absorbed by the scrolling middle, never by the pinned
  title/button row; (2) a visible-frame listener re-runs the
  sizing whenever the display frame really changes (IME
  up/down), capping the window height at the frame so the
  dialog always fits above the keyboard, and pulls the
  focused field into view inside its ScrollView; the
  listener detaches on dismiss. AUDIT of every other
  EditText dialog: day NOTES editor, Add Shift, and Calendar
  Add Event already wrap their forms in ScrollViews and are
  fixed by the shared change; IMPORT SETUP was the one
  remaining non-scrolling EditText body (multiline paste
  field) — its column is now wrapped in a ScrollView like
  the other forms, no visual change. Shopping adds (phone
  page + Duet panel) are inline rows, not dialogs — the ADD
  button sits beside the field, no pinned-action pattern, not
  affected. Message/confirm/picker/LEAVE BY dialogs have no
  text input (no IME); they ride the same sizing and are
  unchanged with the keyboard down. NO layout redesign, no
  theme changes (Ice Cards untouched), HA side untouched
  (Ha.java unmodified). Tests: TestFridge 627/628 (same
  pre-existing date-expired NWS fixture failure as v2.16.1)
  + Code.gs 70/70. Manual pipeline, apksigner OK, badging
  2.16.2/code56, APK 23,475,305 bytes. NOT on-device
  confirmed.
- v2.16.0 fridge-side reskin "Ice Cards" (Dec 27, 2026, Matthew
  brainstormed + locked the direction in the main chat, then
  "Give it another polish pass or two and build away"): THEME
  ONLY — no layout, behavior, navigation or data changes, and
  the hidden HA side is untouched (Ha.java reads zero Retro
  tokens and was not modified). Palette from the Fridge Hub
  badge: deep-teal ground (vertical gradient #0D474E -> #062A2F
  on both shell roots), ice cards #EEF5F2 floating on 6dp
  elevation shadows with 24dp radii and NO outline strokes
  (cardBg/duetPanel/heroBg/FridgeDialog), ink #0B353B,
  secondary #476E66 (brief's #5B7F7A measured 4.0:1 on ice;
  darkened one step in the polish pass for AA small text),
  on-ground text ice #EEF5F2 / muted #9CC2BA (headers, page
  titles, fridge-stats line, Duet header incl. analog clock
  switched to its dark variant), orange #F26B1D rationed via
  tokens (ORANGE_DARK #C2410C kept for small text + the
  primary gradient), hairlines #BFD5CC, dark panels (Keegan /
  Futsal / Weather heroes + rails) now deep teal #07323A with
  their white/amber text unchanged, ticker band near-black
  teal #04222A, phone wave band teal with orange crest, Duet
  6dp orange strip recolored into the ground (zero pixel
  movement). Tab bars: frosted-glass treatment — Duet bar is
  translucent ice over the teal ground with a white hairline
  (no backdrop blur exists in a plain view hierarchy; the
  translucency is the approximation), selected tab = solid
  ice pill + ink text on both shells, old indicator views stay
  in their cells unpainted so layout is byte-identical.
  Type: Inter bundled (assets/fonts/inter_regular.ttf +
  inter_bold.ttf, OFL — see THIRD_PARTY_NOTICES.md), loaded by
  Retro.init() in onCreate with sans-serif fallback; framework
  widgets (checkbox/picker tints) keep the theme font. build.sh
  gained `aapt -A assets` (first assets the app has shipped;
  without it aapt silently dropped the fonts — caught by an
  unchanged APK byte count). Tests: TestFridge 627/628 — the
  one failure ("nws alert segment dedupe") is the pre-existing
  date-expired fixture (alerts end Dec 22, 2026), identical
  before and after the reskin; Code.gs 70/70. Manual pipeline,
  apksigner OK, badging 2.16.0/code54, APK 23,475,305 bytes.
  NOT on-device confirmed.
- v2.16.1 day-chip aesthetic fix (Dec 27, 2026, Matthew:
  "Follow the design aesthetic for the day chips, if it's
  better" — judged better, shipped): the red/orange weekend
  treatment left over from Kelly's red-weekends spec retired
  from every fridge-side calendar grid. Day-of-week header
  chips are now uniform on all four grids (main calendar,
  Duet calendar, Keegan's Work grid, mini-month card): ice
  SURFACE fill with MUTED #476E66 labels; the mini-month's
  labels were already plain muted text on their card, so only
  their red weekend labels changed. Weekend day numbers are
  INK #0B353B, same as weekdays (were RED on the main /
  Keegan / mini grids, ORANGE_DARK on the Duet grid). KEPT:
  the Duet grid's soft-peach ORANGE_SOFT weekend cell fill —
  a subtle tint that preserves the at-a-glance weekend scan
  the red spec was for. Chip geometry (size, padding,
  margins, radius) unchanged; colors only. One note: the
  filled grids' chips sit on the teal ground / dark panels,
  not on an ice card, so the labels ride on an ice chip fill
  to land as "#476E66 on ice" exactly as specified — muted
  text straight on the ground would have been ~1.6:1. No
  layout, behavior or data changes; HA side untouched
  (Ha.java unmodified). Tests: TestFridge 627/628 (same
  pre-existing date-expired NWS fixture failure as v2.16.0)
  + Code.gs 70/70. Manual pipeline, apksigner OK, badging
  2.16.1/code55, APK 23,475,305 bytes. NOT on-device
  confirmed.
- v2.15.9 HA Home Bronco card + popup (Dec 24, 2026, Matthew
  approved the home-bronco mockups then "Good build away"):
  HA side only, fridge pages untouched. (1) Sensi card on the
  Home page moved from upper-right to the lower-left lawn
  (plate 0.035,0.636 w 0.26, no leader, per mockup); content
  and controls unchanged. (2) New Bronco card mirroring it
  lower-right (0.753,0.686 w 0.212): "2025 Ford Bronco",
  status dot + line ("Parked · Home" / "Parked · Away" /
  "Driving"), › chevron. Driving = ignition status ON or
  speed > 0; Home/Away from the device_tracker state. Card
  renders ONLY when FordPass entities exist in the HA states
  list; otherwise Home is exactly as before (Sensi still
  moved). (3) Tap opens a dashboard-width popup matching
  bronco-popup-mockup: header + status pill, live map
  (OpenStreetMap tiles z15, 4x2 grid composited at runtime,
  orange pin at the exact GPS position, attribution drawn
  in; coords from the tracker entity's latitude/longitude
  attributes, fallback the GPS sensor's dict-style state
  parsed by Bronco.parseLatLon; no fix/no network -> dark
  "Location unavailable" panel, never a crash), stat grid
  (Fuel %, Range mi, Odometer mi w/ thousands separators,
  Oil life %, 12V battery %, Tires NORMAL_OPERATION ->
  "Normal", Doors, Lock), controls row: Lock/Unlock button
  (lock.lock / lock.unlock on the discovered lock entity,
  label reflects current state) + Remote Start ToggleView
  (switch.turn_on / turn_off on the discovered ignition
  switch, status text from the remote-start-status sensor);
  both fire via the existing HA call() path and dismiss the
  popup (the 700ms refetch refreshes the Home card).
  ENTITY DISCOVERY: marq24 ha-fordpass ids embed the VIN
  (sensor.fordpass_<vin>_fuel) -- the VIN is NEVER hardcoded
  in code/tests/repo; new pure-Java Bronco class discovers by
  domain + ".fordpass_" marker + exact suffix from the
  states map the Home page already polls (no new poller).
  Tests use a TESTVIN placeholder. Locked areas untouched:
  plates/glows, Master/Living/Dining cards + floaters,
  summary bar, HA bottom nav, every other HA page, all
  fridge-side pages. Sensi/Bronco rects crop-checked on
  Original + Fallout + Minecraft + Frank Miller plates:
  lawn/bed only, no art collision. Desktop tests 628/628
  (28 new Bronco: discovery incl. domain split + suffix
  exactness + lookalike rejection, present/absent, status
  parked/driving/home/away/no-tracker, pct/miles/tires/
  doors/lock formatting incl. unlocked-before-locked trap,
  GPS dict + JSON parse + range rejection, tile URL) +
  Code.gs 70/70 unchanged. Manual pipeline, apksigner OK,
  badging 2.15.9/code53, APK 23,163,860 bytes. NOT
  on-device confirmed.
- v2.15.8 Calendar header fridge stats (Dec 24, 2026, Matthew:
  "add fridge temp, freezer temp water filter life, energy
  draw beside PREV on the main calendar page in just plain
  text no card"): a single plain TextView -- no background,
  border, or pill -- immediately left of the ‹ Prev button in
  BOTH calendar headers (Duet renderDuetCalendar 16sp muted;
  phone renderCalendar 15sp, 12sp + up to 2 lines when
  narrow). Live from Home Assistant via the existing
  ha_url/ha_token config (same prefs the hidden HA side
  uses; no new settings): GET /api/states/<id> for the
  LocalThings Samsung fridge entities
  sensor.kitchen_samsung_refrigerator_tp1x_ref_21k_
  {fridge_temperature, freezer_temperature, filter_usage,
  power} (fridge added to HA Dec 24). Format (FridgeStats,
  pure Java): "Fridge 36° · Freezer 0° · Filter 30% left ·
  3 W" -- temps rounded, power whole watts bare / one
  decimal when fractional. FILTER SEMANTICS: filter_usage
  is percent USED (70 on Dec 24, status normal); Matthew
  asked for filter LIFE, so the line shows remaining =
  100 - usage. Fetched on render + polled every 60s while
  the Calendar tab is shown (tick stops when the view
  detaches / tab changes; render() clears the view ref).
  HA unconfigured, unreachable, or a state
  unavailable/unknown/non-numeric -> that segment is
  omitted; if nothing is usable the text is EMPTY (no
  placeholder, no error). Nothing else touched: fridge
  pages/menus/Settings, hidden HA side, Code.gs all
  unchanged. Desktop tests 600/600 (11 new FridgeStats:
  full Dec-24-live line, temp rounding incl. negatives,
  filter remaining 0/100/edge/out-of-range, power
  whole/fractional/negative, per-segment omission,
  all-missing empty, entity ids) + Code.gs 70/70
  unchanged. Manual pipeline, apksigner OK, badging
  2.15.8/code52. NOT on-device confirmed.
- v2.11.2 weather-radar zoom + split-flap columns +
  constellation dispatch (Dec 22, 2026, Matthew 12:52 AM
  photos): (1) RainViewer free tiles max zoom 7 -- verified
  live: z7/512 real precip PNGs (empty = transparent), z8/9/10
  byte-identical "Zoom Level Not Supported" placeholders
  (v2.11.0 used z8). Now RAIN_ZOOM=7, 3x3 composite viewed
  cropped WX_VIEW_SCALE 2.2 (regional span), 25/50/75mi range
  rings + city label shadows, "no precip in view" when the
  composite is fully transparent. (2) Split-flap: fixed
  columns time|title|location|status (FLAP_COLS), smaller
  type, measure+ellipsis fit per column (flapFit + real paint
  metrics), rows clipped to band, rowH capped so 5 rows fit.
  (3) Constellation showed Minimal: view compared
  BRIGHT_STARS (Star[]) to the style string -- always false,
  silent fallthrough. Dispatch now via tested
  Screensaver.rendererFor(); unknown style / renderer failure
  / Game-with-no-live-game surface on screen instead of
  silently substituting. Desktop tests 533/533 (70 new:
  renderer mapping every picker style, rain zoom/span,
  flap columns disjoint + photo rows fit 1920x1124 and
  1080x675; TZ=America/New_York) + Code.gs 70/70 unchanged.
  Manual pipeline, apksigner OK, badging 2.11.2/code34.
  NOT on-device confirmed.
- v2.11.1 ticker freeze + radar polish (Dec 22, 2026, Matthew
  12:32 AM "ticker stopped ticking" + 12:34 AM radar photo:
  21 live aircraft, ticker band frozen): root cause -- night
  dim paused the ticker and v2.11.0 lifted that pause only
  while the screensaver showed, so waking/preview-exit at
  night re-froze the crawl; plus TickerView's frame runnable
  died permanently if shouldScroll() went false mid-scroll
  (window hidden for camera-permission dialog; no
  onWindowVisibilityChanged restart). Fix: night dim +
  screensaver dim brightness ONLY, ticker crawls in hub and
  under saver, tap-pause only; frame self-heals (500ms
  recheck), onWindowVisibilityChanged + onResume/applyDim
  kick both rows. Radar: true circle from min dimension,
  dark disc rgb(3,20,13), smooth layered-arc wedge sweep
  (fan lines gone), labels nearest 8 only, smaller,
  collision-checked offsets + leader lines + dark offset
  copy, brighter blips. Presence camera LED: Matthew said
  leave it (no burst mode). Desktop tests 463/463 (10 new
  Duet nightDim/tickerScrolls; run TZ=America/New_York) +
  Code.gs unchanged. NOT on-device confirmed.
- v2.11.0 presence screensaver + settings regroup (Dec 22, 2026,
  Matthew "Go for it!"; styles A/E/F/J/O/Q/R/V + Game Mode from
  mocks): Duet-only. Wake on approach default OFF; front camera
  Camera2 analysis-only (no preview surface/record/store),
  framework FaceDetector on <=320px RGB565 at ~3fps + motion
  fallback (Presence.java); permission requested on enable,
  denial/error toasted + status line in Settings. No face/motion/
  touch for timeout (1/2/5/10 min picker, default 2) -> dim
  screensaver overlay above content+tabs, BELOW ticker (ticker
  keeps crawling; night-dim ticker pause lifted while saver
  shows), window brightness 0.08, never screen-off; face/motion/
  tap wakes to previous tab (tap consumed). Styles selectable
  (FridgeDialog list picker): Minimal Clock, Split-Flap
  Departures (real next events), Word Clock (5-min phrasing),
  Lava (animated blobs), Flight Radar REAL adsb.lol (center
  lat/lon fields default town-level 40.56/-79.76, range
  25/50/100 mi default 100, poll 20s while visible, alt_baro
  number-or-"ground" handled), ISS REAL wheretheiss.at (lat/lon/
  alt/velocity/distance/bearing, no fake pass prediction),
  Weather Radar REAL RainViewer (latest frame, 3x3 z8 tiles
  composited, timestamp labeled), Constellation (RA/Dec->alt/az
  ~40 bright stars + lines, honest approx), Rotate 60s, Off
  (dim only). No photo option (Matthew: no pics yet). Game Mode
  default ON + per-team toggles: ESPN scoreboards NFL/NHL/MLB,
  live PIT game overrides saver (black/gold scorebug, period/
  clock, NFL down-distance / NHL shots / MLB count-bases when
  ESPN provides, win% when summary provides, last 3 plays from
  summary plays/drives), returns to chosen style at final; polls
  30s only while saver visible. Settings regrouped DISPLAY /
  SCREENSAVER & PRESENCE / CALENDAR & FAMILY / WEATHER LOCATION /
  AMBIENT / DRIVE TIME / SAVE / SYNC-SHEET / ABOUT, every prior
  row kept; saver controls apply immediately; PREVIEW
  SCREENSAVER NOW for testing. Phone UI frozen (saver section
  shows Duet-only note). Code.gs unchanged, no redeploy.
  Desktop tests 453/453 (69 new incl. real fixtures
  tests/fixtures: adsb/ISS/RainViewer/ESPN scoreboards+summaries
  fetched live Dec 22, 2026; live NHL game was non-PIT and PIT
  NFL post/MLB pre correctly return no-live) + Code.gs 70/70.
  Manual pipeline, apksigner OK, badging 2.11.0/code32/min26/
  target34. NOT on-device confirmed: ChromeOS front-camera
  analysis session, FaceDetector hit rate in kitchen light,
  each style's fit, Game Mode during a live PIT game are
  Matthew's tap test.
- v2.10.5 custom dialogs (Dec 21, 2026): AlertDialog removed
  entirely -- square-top filled dialog buttons (Save/+ADD/SAVE
  SHIFT) persisted through v2.10.2 inset+ripple and v2.10.4 plain
  drawable, in both the button bar and in-content Buttons, while
  identical non-dialog primaries render rounded. Every dialog is
  now FridgeDialog: plain Dialog, transparent window, own rounded
  card root (24dp padding, clipChildren/clipToPadding off up the
  chain), fixed title, body, custom button row inside content.
  All dialog buttons incl. in-content +ADD/CLEAR DAY/DELETE/
  COPY CODE/SCAN QR/IMPORT are TextViews with the exact
  pressable(primaryBg/secondary/destructive) backgrounds of the
  working non-dialog buttons; no Button theme machinery, elevation
  or animator. Form dialogs (add shift, dinner edit) tall 92% with
  scrolling body between fixed title/button row, IME adjustResize;
  narrow screens stack 3+ buttons. Functionality unchanged.
  Desktop tests 384/384 + Code.gs 70/70 unchanged, no redeploy.
  NOT on-device confirmed: Matthew photo of Save/+ADD/SAVE SHIFT
  corners is the proof.
- v2.10.3 Keegan pay week Sat-Fri (Dec 21, 2026, Matthew: "His
  work calendar goes Saturday to Friday, that's how he is paid"):
  KeeganWork.weekStartMs now returns Saturday 00:00 (was Monday),
  so Duet 3-week strip rows are Sat-Fri pay weeks (THIS PAY WEEK /
  NEXT PAY WEEK / PAY WEEK OF <Sat>), dowSatFirst labels SAT..FRI,
  rail total THIS PAY WEEK, and thisWeek() hours sum the Sat-Fri
  pay week. Phone Keegan view shares thisWeek(): header now reads
  "This pay week (Sat-Fri): N shifts - H hrs"; phone mini-month
  grid stays a standard Sun-Sat calendar month (not a week strip).
  Dinner Mon-Sun slots untouched. Next-shift rail unchanged.
  Desktop tests 384/384 (13 net new: strip Sat Dec 19-Fri Dec 25
  for Mon Dec 21, today Sat/Fri/Sun boundaries, month/year edges,
  pay-week total excludes Fri-before + Sat-after) + Code.gs 70/70
  unchanged, no redeploy. On-device verify: strip row 1 SAT 19 ..
  FRI 25 with MON 21 today-orange, Tue 22/Wed 23 navy shifts,
  rail THIS PAY WEEK total includes both shifts.
- v2.8.2 QR camera fix + IMPORT button wrap (Dec 21, 2026, Matthew
  Pixel screenshot: IMPORT SETUP -> SCAN QR toasted "Couldn't open
  the camera — paste..." and reopened the paste dialog; IMPORT &
  TEST CONNECTION wrapped "CONNECTI/ON". Recipe Box scan works on
  the same phone, Fridge Hub's didn't): root-cause class was the
  in-dialog scanner (QrScanner in an AlertDialog, preview/reader
  sizes chosen independently so aspects could differ, error detail
  swallowed — only the exception class name was logged, so the exact
  throw is unrecoverable). Fix ports Recipe Box's working path
  exactly: full-screen QrScanActivity (single frameSize for preview
  surface + ImageReader, back camera preferred/front fallback,
  torch when flash present, wrong-QR hint throttled, cover-fit
  preview), MainActivity requests CAMERA permission before launch
  and launches for result (REQ_SCAN), onActivityResult applies the
  payload via the existing connect flow or toasts the error detail
  and reopens paste import; plain cancel reopens paste silently.
  Decode extracted to pure QrCodes.decodeYuv (Recipe Box logic:
  fast pass, then TRY_HARDER); QrScanner.java deleted.
  SetupCode.looksLikeSetupCode added (same as Recipe Box). Errors
  now log + toast exception class AND message (camera id/frame size
  logged on open; never code/token). IMPORT dialog: both buttons
  single-line, import label 15sp/tighter padding, buttons stack
  full-width below 600dp (Responsive.importButtonsStacked), side by
  side at/above; dialog 92% width when narrow (Duet 80% unchanged).
  Manifest: QrScanActivity exported=false, no orientation lock
  (Duet landscape), configChanges rotation-safe. Code.gs unchanged.
  Desktop tests 300/300 (12 new: QrCodes round-trip/blank/bad-args,
  looksLike x4, import stacking x5) + Code.gs 70/70. On-device
  verify: Pixel IMPORT SETUP -> SCAN QR opens full-screen preview,
  scans Duet/Recipe Box SHARE QR, imports+tests; wrong QR shows
  hint; permission deny -> paste; buttons stacked portrait,
  side-by-side landscape/Duet, label never wraps.
- v2.8.1 phone layout (Dec 20, 2026, Matthew phone screenshot +
  clarifications: "the tabs aren't in a straight line, two are
  lower" / UI sat low): root cause was equal-weight tab buttons at
  phone width (~800dp landscape) wrapping KEEGAN'S WORK and
  WEATHER + SPORTS to two lines inside fixed 56dp height — those
  two tabs sat lower/clipped, ragged row; plus 240+240dp header
  squeezing clock/status into a tall block. Fix: Responsive.java
  breakpoints (narrow <1000dp, compact <600dp; Duet ~1280dp
  unchanged). Narrow: short single-line labels (WORK, WEATHER),
  all tabs same 48dp height, top-aligned row, text vertically
  centered, horizontal scroller with gear pinned outside (always
  reachable), selected tab scrolls into view. Compact header:
  title+clock row, date+status single ellipsized line, slimmer
  wave, page bottom padding 64->28dp. Orientation lock removed
  (phones get portrait; Duet landscape as mounted);
  onConfigurationChanged rebuilds shell preserving tab. Narrow
  audit: calendar grid/day-panel stack, Keegan head/grid/upcoming
  stack, dinner 4->3/2/1 columns by width, weather cols stack +
  metrics 3->2 compact, futsal/keegan date columns narrower.
  Code.gs unchanged. Desktop tests 288/288 (20 new Responsive).
  On-device verify: phone portrait+landscape tab row straight,
  gear reachable, rotate keeps tab; Duet unchanged.
- v2.8.0 QR setup sharing (Dec 20, 2026, Matthew approved):
  Settings -> SHARED GOOGLE SHEET gains SHARE SETUP / IMPORT SETUP
  so a connected device can set up Recipe Box or another Fridge
  Hub without retyping the /exec URL + token. SHARED PAYLOAD SPEC
  (must match Recipe Box exactly, SetupCode.java): setup code =
  "fridgehub-setup-v1:" + Base64URL(no padding) of UTF-8 JSON
  {"v":1,"url":"<sheet /exec URL>","token":"<token>"}; QR encodes
  the full code; optional extra fields ignored on import, this app
  emits only v/url/token. SHARE: landscape dialog, QR bitmap
  (ZXing, EC-M, margin 2) left, warning + selectable monospace
  code + COPY CODE right; disabled with explanation until saved
  URL+token exist; refuses when fields were edited but not
  CONNECTed (shared code must match saved/tested creds).
  IMPORT: paste field (tolerates surrounding message text + line
  wraps, padded/standard base64) + SCAN QR (Camera2 TextureView
  preview + ImageReader YUV -> ZXing decode on bg thread, back
  camera preferred, front fallback for Duet, CAMERA runtime
  permission, denial/error -> paste fallback, wrong-QR keeps
  scanning); success fills fields then connectSheet() saves +
  tests. Code is password-equivalent: family-only warnings in UI
  + SETUP.txt, never logged (errors generic, no payload echo).
  ZXing core 3.5.3 jar bundled in libs/ (curl Maven Central,
  SHA-1 verified ca134921...; build.sh javac cp + d8 input),
  Apache 2.0 notice in THIRD_PARTY_NOTICES.md + Settings footer.
  Manifest: CAMERA permission + uses-feature camera required=false.
  Code.gs UNCHANGED (no redeploy). Desktop tests 268/268 (21 new:
  cross-app fixture exact-match both directions, escapes/unicode
  round-trip, optional/nested fields ignored, paste wrap, padded
  b64, 10 bad payloads rejected without token leak, QR bitmap
  encode->luminance->ZXing decode round-trip). On-device tap test
  pending: SHARE dialog fit on Duet, phone scan of Duet QR,
  permission deny -> paste, Duet scan awkwardness (paste primary).
- v2.7.0 commercial-grade UI consistency polish (Dec 20, 2026,
  Matthew: "Looks for any flaws in the UI and really polish it up
  overall. I want this looking like an expensive paid commercial
  app."): NO functional/protocol changes — Code.gs untouched,
  same prefs/actions/dialog flows, try/catch+toasts retained.
  Design system in Retro.java + MainActivity helpers: refined
  paper/orange tokens with measured contrast (INK 12.3:1, MUTED
  #525D68 6.3:1 replaces #6B7280, text-orange ORANGE_DARK #C2410C
  5.2:1 replaces #EA580C 3.6:1, RED_DEEP #B91C1C, vivid ORANGE is
  accent/fill only), one type family (theme sans-serif-condensed
  -> sans-serif so dialogs/inputs match programmatic text),
  radii system (cards/heroes 16, buttons/cells 12, chips 9, pills
  round, dialogs 20), button hierarchy (primary filled orange
  gradient ORANGE_DARK->ORANGE_DEEP / secondary orange-outline /
  destructive muted-red outline — teal/avocado/dark/red filled
  slabs retired), RippleDrawable pressed feedback on every
  tappable surface (was: none anywhere), card elevation 2dp /
  hero 4dp, eyebrow/pageTitle/sectionTitle/divider helpers,
  styleField (bordered 56dp inputs — Settings fields were
  white-on-white invisible), styleCheck (orange tint, 52dp),
  styleDialog (rounded paper window, 22sp ink title, 17sp
  message, filled primary positive / text negative / red-text
  neutral+destructive, 52dp buttons; DELETE/CLEAR WEEK no longer
  look like SAVE). Flaws fixed by surface — Header/tabs: status
  13sp->14 muted, clock truly centered (title/status equal
  240dp), unselected tabs cream-on-paper invisible -> white +
  border, selected gradient+lift. Calendar: event titles were
  11sp full-color (orange-on-white 2.8:1) -> 12sp ink with
  colored dot, +N more muted bold, selected ring teal -> orange,
  today gradient, chips orange-dark, day panel dividers + empty
  state, mini-month monospace text block ([today] broke columns)
  -> real grid with filled today pill + red weekends. Keegan:
  hero unified (gradient, eyebrow, countdown pill), upcoming
  rows dividers/60dp/ripple, grid today gradient + shift-time
  soft pill, day dialog dividers + red delete hint, add-shift
  eyebrow labels + bordered fields + START/END cream group
  cards, checkbox styled. Futsal: teal gradient hero + countdown
  pill, upcoming dividers, kit reminder soft-orange card.
  Dinner: cells borderless -> white card + border, today soft
  tint + orange ring + TODAY chip, notes grey italic text ->
  cream inset card 48dp tap target, EDIT/NOTES pills 40dp ->
  48dp, empty state italic muted, CLEAR WEEK red slab ->
  destructive outline, edit dialog entry dividers + destructive
  DELETE/CLEAR DAY. Shopping: banners bordered soft-orange,
  input bordered, ADD primary (was avocado), Clear/Refresh
  secondary, rows dividers/60dp/ripple, added-by quiet suffix
  (smaller muted span), done check teal-deep. Weather: metric
  eyebrow labels, forecast ragged text lines -> aligned
  day/desc/H-L columns with dividers, Steelers hero unified,
  headings one size/color. Settings: section titles above field
  labels in hierarchy (labels were teal shouting), help 14->15sp
  muted, SAVE/CONNECT primary, DISCONNECT destructive, EXPORT/
  GITHUB/clear-cache secondary, stale footer "2.4.4" -> 2.7.0
  centered (also Logg header 1.1 -> 2.7.0, SETUP.txt Fire HD 8
  -> Duet). Emoji audit: functional set kept (⚙ 📍 📖 📝 ✎ 🚗
  ⚠ ↻), 🎉 empty states removed, fullwidth ＋ -> +, location
  links shortened to "· drive time ›" with real 48dp target
  (was text+6dp). Desktop tests 247/247 unchanged + Code.gs
  70/70 + node --check (Code.gs byte-unchanged). On-device tap/
  visual test pending Matthew photo — dialog window rounding,
  ripple/elevation rendering, and Duet fit are the things only
  the real screen can confirm.
- v2.6.1 dinner NOTES + CLEAR WEEK + pill buttons (Dec 20, 2026,
  Matthew: "Edit buttons look better. Can we add a notes button beside
  it for Kelly to put cooking instructions? Do the day menu fields
  overwrite each week?"): EDIT restyled as a compact orange-outline
  pill (cream fill, orange text/border) with a matching 📝 NOTES pill
  beside it (soft-orange tint when a note exists), sized to sit side
  by side in Duet landscape day cells; buttons bottom-aligned via a
  weighted spacer. Notes show under the dishes in italic 📝 text
  (tap the note or NOTES): multiline dialog SAVE / CLEAR NOTE /
  CANCEL, try/catch+toast, prefs dinner_notes_i, sync action
  dinnerNotes to Sheet Dinner column D ("Notes" header auto-created
  when D1 blank). Notes are independent of dishes: entry edit /
  CLEAR DAY / dinnerEntries / legacy dinner writes preserve D;
  empty notes clears D only. Old script: note stays local (pull
  never wipes it — DinnerLink.Entry.hasNotesField distinguishes
  "no notes field" from "note cleared") + redeploy toast. CLEAR
  WEEK button beside OPEN RECIPE BOX, confirm dialog, action
  dinnerClearWeek clears B+C+D all 7 rows; old-script fallback loops
  legacy per-day clears + toast warning Sheet notes may remain.
  WEEK ANSWER (verified in code): NO auto-overwrite — days are
  persistent Mon-Sun slots (prefs dinner_*_0..6, Sheet rows 2-8,
  no week/date key, no Monday reset anywhere); last week's menu
  stays until edited/cleared/CLEAR WEEK. Footer on the tab says so.
  Shared contract with Recipe Box (parallel build). Desktop tests
  247/247 (11 new: notes parse present/absent/null/positional,
  cleanNotes, display, params, entry-delete/clear keeps notes,
  note-only day) + Code.gs tests 70/70 (19 new: D header, notes
  GET/POST/JSON-body, preserve-D on all entry writes, empty clears
  D only, hand-typed D, clear week B+C+D/labels/shopping) +
  node --check. Requires updated Code.gs redeployed as NEW VERSION
  (same /exec, same TOKEN, no new permission) for notes/clear-week
  sync. On-device tap test pending.
- v2.6.0 multi-entry dinner days + EDIT button (Dec 20, 2026, Matthew:
  "put an edit button on the fridge list to manually edit days" + "add
  multiple recipes to one day. Maybe when adding just confirm what
  exists? And add to it?"): a dinner day is now a LIST of entries
  {name, recipeId?} (shared spec with Recipe Box + Code.gs). Sheet
  Dinner tab: B = names joined " + " (Kelly-readable/editable), C =
  JSON array string of entries (authoritative when present/parseable;
  legacy plain-recipeId C still reads as one linked entry, whole B as
  its name). action=get rows {day, menu joined, recipeId = first
  linked entry id or "" (old-client compat), entries:[{name,
  recipeId}]}. New write action dinnerEntries (day + entries JSON
  array string; GET param, POST form, or JSON body; empty clears B+C).
  Legacy dinner/dinnerSet single write sets one entry B/C-consistent;
  recipeId absent preserves the link only when the day currently holds
  exactly one entry (backward-compat tests green; no link smearing
  from a multi-entry day). Kelly hand-editing B: if B differs from the
  joined C names, B wins — split on " + ", recipeId preserved only by
  name match (exact, then case-insensitive, each id consumed once);
  renaming unlinks, clearing B clears the day. DINNER tab stacks
  entries per day (each linked 📖 underlined tappable -> Recipe Box
  recipe_id deep link as v2.5.0; manual plain), explicit ✎ EDIT button
  per day (cell tap also edits) -> dialog listing existing entries
  with per-entry DELETE, add-manual field (+ ADD; typed-but-not-added
  text counts on Save), CLEAR DAY, Save via dinnerEntries; plain
  LinearLayout-in-ScrollView, try/catch+toast on open/add/delete/
  clear/save, refresh after save; OPEN RECIPE BOX kept. Local prefs
  dinner_entries_i JSON + dinner_i/dinner_recipe_i compat mirrors.
  Old script (dinnerEntries unknown action): falls back to legacy
  joined-text + first-link write with a redeploy toast — no text lost.
  Fresh install (no dinner saved, not connected) shows one generic
  Friday demo day (linked + manual); never stored/synced. Pure logic
  DinnerLink.java (entries parse legacy/new, reconcile, joined label,
  JSON round-trip, add/delete); desktop tests 236/236 (30 new) +
  Code.gs tests 51/51 (23 new: multi write/read GET/POST/JSON-body,
  legacy compat, hand-edit B reorder/rename/clear/duplicates, clear,
  old dinner write). Requires updated Code.gs redeployed as a NEW
  VERSION (same /exec, same TOKEN, no new permission) for multi-entry
  sync; until then the tab works locally + legacy fallback. On-device
  tap test pending.
- v2.5.0 dinner -> Recipe Box linking (Dec 20, 2026): a dinner planned
  from Recipe Box carries its recipe id through the shared Sheet (Dinner
  tab column C `recipeId`; action=get rows gain optional `recipeId`,
  absent/null/blank = plain text dinner as before). DINNER cell shows the
  menu name with 📖 + underline when linked; tapping the name launches
  Recipe Box (com.muse.recipebox, manifest <queries> already present)
  with extras `recipe_id` and `recipeId` + NEW_TASK, not-installed dialog
  if missing; tapping elsewhere in the cell still edits. Edit rule:
  saving the same name preserves the link, changing/clearing the text
  drops it (dialog says so when linked); writes always send `recipeId`
  (empty = clear) on action=dinner, retrying once as dinnerSet on
  "Unknown action". Pure logic DinnerLink.java; desktop tests 206/206
  (24 new: parse with/without/numeric/null/alias/positional ids, escapes,
  preserve/clear). Requires the updated Code.gs (recipeId column)
  redeployed as a new version for links to flow; on the old script the
  tab behaves exactly as v2.4.4. On-device tap test pending.
- v2.4.4 shift default location full address (Dec 20, 2026, Matthew
  photo: first saved shift OK but LEAVE BY couldn't find bare
  "Walmart Pittsburgh Mills" -- suite fix v2.4.3 doesn't cover a bare
  mall name). Default location now "Walmart Pittsburgh Mills, 2010
  Village Center Dr, Tarentum, PA 15084" (Walmart Supercenter #3838,
  verified walmart.com/store/3838-tarentum-pa). Stored default equal
  to old bare name auto-migrates on first launch (custom preserved);
  pending local shifts with old location migrated too so their
  LEAVE BY works pre-iCal-catch-up. The already-saved Google
  Calendar event keeps old location text until edited there; future
  shifts get full address. Desktop tests 182/182 (7 new). On-device
  tap test pending.
- v2.4.3 LEAVE BY simplification (Dec 20, 2026, Matthew photos: PPG
  Paints Arena correct 41 min/25 mi, Huston MS correct 4 min/1.3 mi,
  but Lochlan orthodontist "Pediatric Dentistry of Pittsburgh, 1600
  Pacific Ave Ste 1&2, Natrona Heights, PA 15065, USA" -> "Couldn't
  find the event location" -- business prefix + suite breaks
  Nominatim). Query variants now simplify progressively: raw (trailing
  ", USA"/"United States" stripped) -> suite/unit/floor/court stripped
  (segment + inline, incl. "Ste 1&2", "#4", "Fl 12", "\u2014 Court 2"
  tail) -> street-address-only (first house-number segment onward:
  "1600 Pacific Ave, Natrona Heights, PA 15065") -> business +
  city/state -> v2.4.2 locality-enriched form. All bounded attempts
  first in that order, then unbounded; deduped, limit=5 nearest
  candidate, sanity gate + cache-only-sane unchanged (failed geocodes
  were never cached, so no cache-version bump needed). Desktop tests
  175/175 (13 new: exact ortho chain, PPG/Huston regressions, court
  tail, state-name). Live smoke Dec 20: street-only bounded query
  resolves 1600 Pacific Ave, Natrona Heights; OSRM from New Kensington
  center 13 min / 5.4 mi (leave ~2:37 PM for Jan 7 3 PM w/ 10-min
  buffer). On-device tap test pending.
- v2.4.2 LEAVE BY geocode fix (Dec 20, 2026, Matthew photo: Huston
  Middle School drive 25h52m / 1,377 mi, leave Mon for Tue practice —
  Nominatim limit=1 + bounded=0 bias resolved a far same-name school
  and the wrong route stuck in the 30-day cache). Fixes: bare
  locations enriched with home locality ("Huston Middle School, New
  Kensington, PA"; locality derived from home address, fallback New
  Kensington, PA); query variants enriched/raw × bounded/unbounded,
  bounded=1 viewbox ±0.75° around home first; limit=5, nearest
  candidate to home wins; sanity gate >120 mi straight / >150 mi
  routed = suspect: dialog warns "matched a place X away — probably
  the wrong ..." + add city/state hint, NO leave-by shown, never
  cached; matched place short display name shown in dialog; cache
  keys versioned (geo2_/route2_) so pre-fix wrong entries invalidate
  on upgrade; Settings DRIVE TIME gains "Clear drive-time cache"
  (removes all versions). Desktop tests 162/162 (26 new). One live
  Nominatim smoke: enriched+bounded query returned 0 candidates
  (school is in Lower Burrell, not New Kensington — city mismatch),
  so the raw+bounded variant is the expected hit; on-device tap test
  is the real verification. Expected: Huston MS Lower Burrell area,
  a few miles, ~10-15 min drive.
- v2.4.1 Keegan filter fix (Dec 20, 2026, Matthew: "Can't use his
  name as a keyword, it pulls his dentist appts and such"): default
  keywords "Keegan, Walmart" -> "Walmart" only. Stored setting equal
  to old default (or subset containing keegan) auto-migrates to
  "Walmart" on first launch; custom edits beyond old default
  preserved. "-word" entries veto matches (hint example "Walmart,
  -dentist, -ortho"); exclusions-only means default minus those.
  App-created "Keegan — Walmart" shifts match via Walmart; locally
  pending shifts always shown regardless of keywords (isShift).
  Desktop tests 136/136 (17 new). On-device pending. Immediate
  workaround on v2.4.0: Settings keywords -> just "Walmart".
- v2.4.0 manual Keegan shift entry (Dec 20, 2026, Matthew: "click the
  blank calendar day and a box pops up selecting start and stop time
  on a selector wheel? ... can they go into our calendar that way?"
  + "Have them invite Kelly also"): Keegan tab gains a compact month
  grid (Prev/Next, shift days dotted w/ start time) beside upcoming
  shifts; tap blank day -> ADD SHIFT dialog (title/location fields,
  start/end NumberPicker wheels hour/min-15/AM-PM, live summary,
  overnight end rolls +1 day, >18h/equal wheels rejected, "Invite
  Kelly" checkbox default on + email field); tap shift day -> list +
  ADD ANOTHER; tap upcoming shift -> DELETE SHIFT (confirm). Writes
  ride the existing Apps Script (iCal is read-only): new Code.gs
  actions addShift/deleteShift, CalendarApp.createEvent on target
  calendar (Settings keegan_calendar_target, blank=primary, ID or
  exact name), title "Keegan — Walmart", location default "Walmart
  Pittsburgh Mills" (Settings keegan_default_location), description
  "Added from Fridge Hub", guests+sendInvites for Kelly (email from
  Settings shift_invite_email pref / dialog field, stored ONLY in
  tablet prefs, never hardcoded/committed; Code.gs fallback =
  SHIFT_INVITE_EMAIL script property, placeholder only in repo).
  Delete by eventId when stored, else title+start window search
  (ambiguity refused); CalendarApp deleteEvent has no sendInvites
  option, so no cancellation email guarantee (documented). Local
  pending-shifts list (prefs keegan_pending_shifts) merges into the
  tab immediately, deduped/pruned when iCal feed catches up (title +
  start within 2 min; future shifts kept, stale past pruned at 7d);
  delete tombstones (keegan_deleted_shifts, 7d) hide feed-lag
  resurrections. Old script "Unknown action" -> redeploy-help dialog,
  shopping/dinner unaffected. Matthew must redeploy Code.gs as new
  version + approve Calendar permission once (SETUP.txt section).
  Pure logic ShiftEntry.java; desktop tests 119/119 (39 new).
  On-device pending.
- v2.3.0 KEEGAN'S WORK tab + OPEN RECIPE BOX (Dec 20, 2026, Matthew:
  fridge is magnetic, no printed mount; Kelly pulls tablet off to cook):
  new tab between CALENDAR and FUTSAL filtering fetched iCal events by
  keywords (Settings -> Calendars -> "Keegan's Work keywords", pref
  keegan_keywords, default "Keegan, Walmart" - generic "work" omitted
  to avoid over-matching). NEXT SHIFT/ON SHIFT NOW hero (tappable
  location -> LEAVE BY), upcoming shifts (cap 20), this-week Mon-Sun
  shift count + hours (timed durations only). Pure logic KeeganWork.java;
  desktop tests 80/80 (19 new). DINNER tab gains OPEN RECIPE BOX button
  under the menu -> getLaunchIntentForPackage(com.muse.recipebox) +
  NEW_TASK; manifest <queries> for package visibility (targetSdk 34);
  not-installed dialog. Reciprocal FRIDGE HUB button shipped in Recipe
  Box v1.4.4. Tab text 17->15sp to fit 6 tabs + gear. On-device pending.
- v2.2.0 LEAVE BY drive time (Dec 20, 2026, Matthew, from Feb 2027
  calendar photo): event locations are tappable (Calendar day panel +
  Futsal hero/upcoming) → dialog with approx drive minutes/miles from
  home and LEAVE BY = start − drive − arrive-early buffer (Settings,
  default 10 min); leave-now/already-started states; all-day events show
  drive only. Geocode via OSM Nominatim (identifying UA, viewbox bias
  from weather lat/lon, 1.1s spacing, results cached in prefs by hashed
  normalized key), route via OSRM public router (overview=false, cached
  30 days by home+dest pair). No live traffic, no directions. Routing
  failure with both points geocoded → labeled straight-line estimate
  (1.3x distance @ 30 mph). Home address in prefs only, sent only to
  Nominatim on tap, never logged (URLs not logged). DriveTime.java pure
  parsers/math; desktop tests 61/61 (26 new). One live smoke check of
  Nominatim+OSRM response shapes Dec 20. On-device tap test pending.
- Framework-only Java, programmatic views, no AndroidX, no external libs.
  HTTP via HttpURLConnection, JSON via org.json, iCal parsed by hand.
- Manual pipeline `./build.sh`: aapt → javac (release 8) → d8 `--min-api 26`
  → zipalign → apksigner (debug keystore). Verified + badging checked.
- v2.1.0 modernization (Dec 20, 2026, Matthew: "Build that now for
  modern devices. I won't be using it on the fire. Update the icon to
  a fridge and calendar."): minSdk 22->26, targetSdk 22->34 (kills the
  ChromeOS 'older version of Android' sideload warning; Fire HD 8 no
  longer supported, v2.0.0 was last for it). New fridge+calendar
  launcher icon (generate_icon.py, PIL): legacy PNG mipmaps
  mdpi-xxxhdpi + adaptive icon w/ PNG foreground. Root cause of the
  ChromeOS launcher hang after update/reboot ('IconUtil: Failed to
  decode icon', densities 240/320/480): manifest icon pointed at a
  layer-list drawable, not a decodable bitmap/mipmap. Now
  @mipmap/ic_launcher + roundIcon. Settings/prefs unchanged, installs
  over v2.0.0. Desktop tests 35/35. On-device verify pending: no
  old-Android warning, shelf icon renders, launcher launch post-reboot.
- v2.0.0 redesign (Dec 20, 2026, Matthew's direction + wall-calendar
  inspiration image): paper/charcoal/vivid-orange palette with orange
  wave accent (WaveView), big readable type. CALENDAR is now a FULL
  MONTH grid (Kelly's ask): orange weekday chips, red weekend numbers,
  today filled orange, event titles in cells (color-coded, +N more),
  Prev/Next/TODAY nav, tap a day for the side panel with full detail,
  next-month mini calendar. iCal window widened to -45/+120 days.
  WEATHER tab leads with BACKYARD conditions from Matthew's Ambient
  Weather WS-2902 (api.ambientweather.net/v1/devices, API key +
  application key pasted in Settings, stored in prefs, never logged;
  temp/feels/dew/humidity/indoor, wind+gust+compass, rain hr/today,
  pressure + trend vs ~30-min-ago reading, UV, solar; 5-min refresh,
  cached + stale warning; Open-Meteo forecast + Steelers below).
  Other tabs restyled to the new palette. Settings adds Ambient keys,
  VIEW ON GITHUB, version footer. Desktop tests tests/TestFridge.java:
  35 checks (month math incl. leap/shift/cells, Ambient parser incl.
  quoted/null/error payloads). On-device visual confirmation pending
  Matthew/Kelly photo on the Duet. v1.1.2 APK kept as
  `Fridge-Hub-v1.1.2-code4-backup.apk`.
- v1.1.2 fix (Dec 19, 2026, from Matthew's 9:00 PM on-device photos —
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
  verification pending Matthew's next photo — visual fix NOT yet
  confirmed.
- v1.1.1 fix (Dec 19, 2026, from Matthew's on-device photos): ESPN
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
- **KEEGAN'S WORK** — keyword-filtered shifts (default `Keegan, Walmart`),
  next-shift hero, weekly hours, mini month grid; tap a day to add a
  shift with time wheels (writes to Google Calendar via Apps Script,
  invites Kelly), tap a shift to delete. Pending list bridges iCal lag.
- **FUTSAL** — same events filtered by keywords (default
  `futsal, dragons, lochy, soccer`, editable), next-up countdown card,
  upcoming list with location/court.
- **DINNER** — Mon–Sun grid (persistent slots, no Monday auto-clear;
  CLEAR WEEK button for a fresh start); each day holds a list of dishes
  (stacked) plus optional 📝 cooking notes under them, ✎ EDIT pill per
  day to add/remove/clear dishes, 📝 NOTES pill for instructions. A dish planned from
  Recipe Box shows 📖 + underline and tapping its name opens that recipe;
  planning onto a day that already has dishes adds to it. Local storage;
  syncs to the shared Sheet's "Dinner" tab (B = names joined " + ",
  C = entries JSON, D = Notes) via the Apps Script when connected. Kelly editing
  column B directly works: " + " separates dishes, links follow names.
- **SHOPPING** — shared Sheet's "Shopping" tab via the Apps Script: tap to
  check off (writes back, script verifies the row still holds that item),
  add item (append, added-by "Fridge"), clear checked (script deletes
  checked rows, keeps unchecked). Local-only list + banner when not
  connected. Polls every ~3 min while the tab is visible; cached list + stale banner
  if the Sheet can't be reached.
- **WEATHER + SPORTS** — backyard station first (Ambient Weather keys in
  Settings; 5-min refresh, cached), then Open-Meteo forecast (no key) for
  New Kensington, PA (40.56, -79.76; editable): current, today H/L, 5-day.
  Steelers next/last game + record via ESPN. Forecast refresh 30 min.
- **⚙ SETTINGS** — iCal URLs/labels, futsal keywords, lat/lon, Ambient
  Weather API + application keys, keep-on, night dim, Apps Script Web
  App URL + token with CONNECT test / DISCONNECT, EXPORT LOG, GitHub link.

### Ambient Weather keys
ambientweather.net → sign in → Settings (gear) → API Keys → create an
API key and an application key → paste both in Fridge Hub ⚙ → SAVE.
Keys live only in tablet prefs; never commit or screenshot them.

## Matthew's setup steps

### 1. Calendar (secret iCal address)
On a computer: Google Calendar → ⚙ Settings → pick a calendar (left sidebar)
→ **Integrate calendar** → copy **"Secret address in iCal format"**.
Paste into Fridge Hub ⚙ (label it, e.g. "Matthew"). Repeat for Kelly's
calendar / a futsal calendar if shared with you. Treat the URL like a
password — anyone with it can read that calendar.

### 2. Shared Google Sheet + Apps Script (Shopping + Dinner)

Plain-text version for Matthew: `SETUP.txt` (he receives it + `Code.gs`).

1. **Create the Sheet.** Any name, e.g. "Fridge Hub". **Share it with Kelly
   as Editor** — that's the whole point of the Sheet backend: you, Kelly,
   and the fridge all edit the same lists. Kelly just edits the Sheet;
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
missing. Kelly typing items into the Shopping tab works too; `x`, `TRUE`,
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
  serialized with LockService; Kelly editing the sheet directly in the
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
- `SETUP.txt` — plain-text setup steps handed to Matthew with `Code.gs`
- `Fridge-Hub.apk` — signed, verified build (45,771 bytes at v1.1);
  `Fridge-Hub-v1.0-code1-backup.apk` — previous build, kept as backup

## GitHub publishing (standing instruction, Dec 19, 2026)

Matthew asked to keep this app published to his GitHub like AD5X Monitor /
Quest Voice Box: public repo https://github.com/Th1rdm4n/fridge-hub (MIT),
local publish copy at ~/workspace/fridge-hub-github/fridge-hub, release per
revision with sideloadable APK attached. Update the repo on every revision
without asking. Publish copy scrubs family demo data (names/school/workplace)
and contains only the placeholder Apps Script TOKEN — never commit real
tokens, secret iCal URLs, keystores, or build artifacts.

## Code.gs shared Recipe Box sync (Dec 20, 2026, with Recipe Box v1.5.0)
Canonical backend stays apps-script/Code.gs. New actions recipesList /
recipeUpsert / recipeDelete (POST form or GET; JSON body also accepted)
back a "Recipes" tab (id/owner/updatedAt/deleted/json, auto-created).
First sync claims ownership; anyone may edit (shared favorites/notes/
cooked), only the stored owner may delete/resurrect — enforced
server-side, upserts preserve the stored owner, last-write-wins on
updatedAt (stale/equal returns applied:false + stored row). Recipe json
>45k is stripped to fit Sheets' 50k cell cap (_truncated flag). Dinner
tab gains column C recipeId: dinnerSet/dinner with recipeId present sets
or clears ("") the link, absent preserves it (old clients compatible);
action=get dinner rows now {day,menu,recipeId}. Shopping/shifts
unchanged. Matthew must paste + redeploy as NEW VERSION (same /exec,
same TOKEN) before Recipe Box sync works; no new Google permission.
Tests: tests/TestCodeGs.js 28/28 (Node, mocked Sheets) + node --check.
Fridge app dinner-tap deep link is a separate Fridge Hub revision:
launch com.muse.recipebox with extra "recipe_id"=<uuid> (or
recipebox://recipe/<uuid>); manual dinner edits must send recipeId=""
to unlink, preserving sends the stored recipeId.

## Code.gs multi-entry dinners (Dec 20, 2026, with Fridge Hub v2.6.0)
Dinner column C is now the entries JSON array (header "Entries (JSON)",
auto-renamed from "RecipeId"; legacy plain-id cells still read). New
action dinnerEntries; get rows gain entries[]; legacy dinner/dinnerSet
unchanged in shape. Hand-edited column B wins over C with name-match
link preservation (see v2.6.0 entry above). Matthew must paste +
redeploy as NEW VERSION (same /exec, same TOKEN) before multi-entry
sync / Recipe Box add-to-day works; no new Google permission. Tests:
tests/TestCodeGs.js 51/51 + node --check (via a .js copy; node rejects
the .gs extension directly).

## Code.gs dinner notes + clear week (Dec 20, 2026, with Fridge Hub v2.6.1)
Dinner column D = Notes (header auto-created when D1 blank).
action=get rows gain notes ("" default); new dinnerNotes (day+notes,
GET/POST form/JSON body; empty clears D only; returns {ok,day,notes});
dinnerEntries/dinner legacy writes preserve D; new dinnerClearWeek
clears B+C+D on all 7 day rows, returns {ok}. All existing actions
backward compatible. Matthew must paste + redeploy as NEW VERSION
(same /exec, same TOKEN, no new permission) before notes/clear-week
sync; until then notes stay on the tablet and CLEAR WEEK falls back
to legacy per-day clears. Tests: tests/TestCodeGs.js 70/70 +
node --check (via a .js copy).

## v2.8.1 phone layout + publish-copy .git loss (Dec 20, 2026 ~11:55 PM)
Matthew's phone photo showed KEEGAN'S WORK / WEATHER + SPORTS tabs
wrapping to two lines and sitting lower than the rest. v2.8.1
(versionCode 19, published) makes the tab row one straight line
(same height, top-aligned, single-line labels; WORK/WEATHER short
labels + horizontal scroller <1000dp, gear pinned), compact phone
header, portrait supported with stacked layouts, rotation keeps tab.
Duet landscape unchanged. On-device confirmation unrecorded.
WARNING: the v2.8.1 publish sync deleted ~/workspace/fridge-hub-github/
fridge-hub/.git; source was pushed via GitHub API instead (history
intact on GitHub). Re-clone the publish copy before the next
git-based publish; do not rsync --delete over it again.

## v2.9.0 Duet B one-screen profile (Dec 21, 2026)
Matthew chose Mock B (today rail) + one-screen hard rule. Same app:
Duet profile auto on large landscape (>=1000dp, wider than tall),
Settings DISPLAY Auto/Phone/Duet override; phone UI frozen.
Bottom tabs full labels + gear, small logo, orange accents,
analog+digital clock. Every Duet tab fixed header/content/bottom
tabs, no page scroll; lists scroll inside panels only.
Calendar grid (2 chips/cell +N more, no mini month) + today rail
(agenda LEAVE BY, tonight dinner tap-to-recipe, tomorrow).
Keegan rail next shift/LEAVE BY/week hours/ADD SHIFT/week strip.
Futsal rail countdown/kit checklist (persisted)/SportsYou.
Dinner+Shopping combined screen from either tab (7 days visible,
EDIT/NOTES pills, clear week/checked, progress bar).
Weather+Sports: backyard hero 8 metrics + forecast; Steelers/
Penguins/Pirates ESPN schedule endpoints (all "pit", verified
live Dec 21: Steelers 8-5-1 IN SEASON, Penguins 15-18-3 IN
SEASON, Pirates 82-80 OFFSEASON next Mar 25). Season state
data-driven: live, or next <=21d, or last <=7d = full card;
preseason/spring next 22-45d = SPRING TRAINING badge; else
dimmed offseason strip with return date. Live = gold border +
big score line. No protocol/Code.gs changes.
Tests 323/323 (23 new Duet/Sports). Manual pipeline, apksigner OK,
badging 2.9.0/code21/min26/target34. No emulator: on-device
one-screen check is Matthew's per tab.

## v2.9.1 Duet photo fixes (Dec 21, 2026)
Matthew installed v2.9.0 on the Duet, sent photos per tab, approved
fixing all observations; Duet goes into beta-test service after.
Phone UI frozen; Code.gs unchanged (no redeploy for this release).
1. Keegan: strip was SUN..SAT over Monday weekStartMs (every date
   one weekday off, SUN 21 for Mon Dec 21). Now Monday-first,
   THREE weeks (this/next/week-of) tap-to-add, shift days filled
   navy + gold border with shift time in-cell ("4:30–10:00 PM"),
   today orange, past dimmed, "+ add" on empty future days.
   Upcoming rows compacted (location link 34dp floor on Duet).
2. Futsal: kit rows 48->40dp/17sp, hero/times/pills tightened so
   SPORTSYOU button (56dp) sits fully inside the teal rail
   (was clipped to an empty white bar).
3. Tabs: DINNER+SHOPPING combined into one Duet tab
   ("DINNER + SHOPPING", weighted 1.55), SHOPPING tab hidden on
   Duet only (phone keeps both), WEATHER + SPORTS weighted 1.4,
   gear 0.55, labels 15sp/no letter-spacing — final S no longer
   clips. Combined tab highlights for either dinner/shop state.
4. Dinner+Shopping: shopping rows 48dp, list bottom padding +
   fading edge (6th item was a clipped sliver), "(Recipe Box)"
   tag dropped on Duet (person names kept as "· Kelly"),
   "((360g))" collapsed to "(360g)" on display.
5. Calendar cells: single-line chips ("4:30 PM Keegan — Wal…")
   so 2 chips + "+N more" fit the ~97dp cell (two-line chips
   overflowed; Dec 22 futsal practice clipped away).
6. Calendar: duplicate header clock removed (rail clock stays,
   nav moves right); rail dead middle filled with COMING UP
   (next 7 days after tomorrow, up to 5, scrolls in panel).
7. Weather+Sports: NEXT/LAST use abbreviations ("NYR @ PIT",
   "PIT 13 – BAL 13 • Sun Dec 20"), standing "…Division"
   dropped, forecast conditions shortened (Overcast->Cloudy,
   Partly cloudy->Partly, Snow showers->Snow), team lines 18sp.
Tests 341/341 (18 new v2.9.1) + Code.gs 70/70. Manual pipeline,
apksigner OK, badging 2.9.1/code22/min26/target34. No emulator:
on-device beta check is Matthew's per tab.

## v2.10.0 Duet bottom ticker B (Dec 21, 2026)
Matthew picked mock B (two-row) using dead bottom band; phone UI
frozen, ticker Duet profile only, all tabs, below tab bar, content
weight shrinks (one-screen holds). Black band, orange rule/labels/
dot separators, custom TickerView marquee (slow, seamless wrap,
static if fits), tap band pause/resume both rows, pauses during
night dim. Settings DISPLAY toggle "Bottom ticker on Duet",
default on.
SCORES row: ESPN public scoreboards NFL/MLB/NBA only (Matthew's
three; NHL excluded from ticker) — site.api.espn.com
football/nfl, baseball/mlb, basketball/nba /scoreboard, verified
live Dec 21 (NFL 16 events incl NE@KC pre, NBA 10 pre tonight,
MLB Feb pre). Live: all in-progress "NFL CAR 17 @ PIT 13 Q4 2:31"
(MLB inning detail, NBA Q/OT+clock, halftime detail). No live:
today's FINALs + NEXT within 7 days (MLB February excluded).
Refresh 60s live / 5min otherwise, cached last good in prefs,
offline keeps cached row.
NEWS row: ALERT segments first from official NWS api.weather.gov
active alerts zone=PAC003,PAC129 (Allegheny+Westmoreland counties;
verified Dec 21: 200, zero active = contributes nothing), checked
every 5min, "ALERT Winter Storm Warning — Allegheny, Westmoreland
until Tue 6:00 AM". Then WORLD BBC World RSS, US NPR National
(feeds.npr.org/1003), PGH WTAE Local News RSS
(wtae.com/local-news-rss) — all verified fetchable Dec 21;
interleaved round-robin with tags, 8/feed, dedupe, 140-char cap,
CDATA/entity/tag cleaning, refresh 15min, cached. Checked and NOT
used: Allegheny County RSS 403, Westmoreland County RSS is promo
news-flash not alerts, WPXI /rss 404 + CBS Pittsburgh HTML,
PulsePoint no verified local agency feed. No scraping sources
(no CrimeRadar/Broadcastify).
Ticker.java pure parsers + TickerView.java marquee. Tests 363/363
(22 new ticker: leagues/feeds tables, live/final/next formats,
MLB inning, NBA OT, halftime, far-future excluded, RSS
CDATA/entities/dedupe/cap, interleave tags, NWS zero/dedupe/
alerts-first) + Code.gs 70/70 unchanged. Manual pipeline,
apksigner OK, badging 2.10.0/code23/min26/target34. No emulator:
on-device check Matthew's (scroll speed, tap pause, night pause,
toggle off/on, one-screen per tab with band).

## v2.10.1 Duet full-height + calendar fit (Dec 21, 2026)
Matthew's v2.10.0 photo: cream/white band below ticker, calendar
2nd chips half-clipped, rail scrollbar visible.
Root cause (band): hideSystemBars omitted LAYOUT_HIDE_NAVIGATION/
LAYOUT_FULLSCREEN (Fire OS nav-bar lesson), so on ChromeOS a
system-bar inset sat under the root and window background showed
below the ticker; manifest also declared no resizeableActivity/
maxAspectRatio/supports-screens, so ChromeOS could letterbox.
Fix: Duet profile adds LAYOUT_* flags + decor fitsSystemWindows
false (phones keep inset behavior), root setContentView explicit
MATCH_PARENT both shells, manifest resizeableActivity=true,
maxAspectRatio=2.4, supports-screens resizeable, configChanges
+smallestScreenSize|screenLayout|density.
Calendar: height budget in Duet.java (strip 6 + tab bar 78 +
ticker 76; at logical 675dp content=515, rows ~71). Compacted
page padding 8->4, header title 30->28/bottom pad 8->4, nav
52->46, weekday row 15sp/6pad -> 13sp/4pad, cell pad 3->2,
day num 17->15, chips 12sp/3pad -> 11sp/1pad, "+N more" 11->10.
2 chips + "+N more" fit ticker on and off (desktop-tested).
Rail: panelScroll scrollbars disabled (all Duet panels), rail
clock 84->72/time 38->34, agenda weight .85->.7, dinner/tomorrow/
COMING UP rows compacted so COMING UP shows without clipping.
Tests 371/371 (8 new height-budget) + Code.gs 70/70 unchanged.
Manual pipeline, apksigner OK, badging 2.10.1/code24/min26/
target34. No emulator: on-device check Matthew's (band gone,
Dec 1/6/8/20 second chips full, no rail scrollbar, ticker
off/on one-screen per tab).

## v2.10.2 dialog button clipping + selected-day rail (Dec 21, 2026)
Matthew's photos: filled dialog buttons (Save/+ADD/SAVE SHIFT)
square top corners, rounded bottoms. Root cause: custom rounded
background exactly on Material Button bounds with elevation +
default stateListAnimator, inside dialog containers clipping
children at their top edge; outlined buttons hid it (white on
paper). Fix in styleDialog (all dialogs funnel through it: day
detail, shift add/edit/confirm, dinner edit/notes, clear week,
shopping, setup import): traverse decor view, every Button gets
stateListAnimator=null, elevation=0, background inset 2dp inside
bounds, top/bottom margins >=4dp; non-scroll parents
clipChildren/clipToPadding=false (ScrollViews keep clipping).
Dialog positive margins top 4->8.
Calendar rail redesign: ONLY selected day -- big date, that
weekday's dinner + notes (full wrap, recipe tap kept), that day's
events (full titles wrap, time range, LEAVE BY locationLink).
TONIGHT/TOMORROW/COMING UP and rail clock removed. Default
today; tap day updates; Prev/Next shift selection with month
(clamped), TODAY resets month+selection. Agenda internal scroll
only; one-screen holds.
Tests 371/371 (TZ=America/New_York; NWS expiry format is TZ-
sensitive) + Code.gs 70/70 unchanged. Manual pipeline,
apksigner OK, badging 2.10.2/code25/min26/target34. Dex strings
confirm SELECTED DAY present, COMING UP gone. No emulator:
on-device check Matthew's (dialog corners all round, rail
follows tapped day, dinner/notes match weekday).

## v2.13.0 Home Assistant side (Dec 23, 2026)
Matthew authorized build + publish with real house/backyard/pub art
("Keep real art. No issues."). HA logo+text top-right (clock nudged
left), tap toggles HA overlay; Fridge side + Settings unchanged.
HA pages: Home (house plate, window glows, Master label-only dark,
porch static dusk/dawn, Backyard/Sensi cards), Lights (was Devices;
room groups, chips, All Off), Climate (Sensi center, fan On/Auto/Off,
outdoor temp plain upper-right, furnace/AC glow), EcoFlow, Printer
(Room/Machine/Camera popup placeholder, long file card, filament
slots), Weather (Forest View Park Plan + weather.home forecast),
Backyard (fence/overhead on/off no dim, Pool Temp, Pub Shed push,
temp+moon plain text), Pub Shed (Bar #1/#2 neon+blue glow, Bar Wall
RGB animated strip, overhead strands), Settings far right (HA URL
default http://10.0.0.156, token password field prefs-only, poll
interval, Test Connection, entity mapping). No Devices tab. REST
poll /api/states ~15s while HA visible; service calls POST. No token
= -- values + banner, no crash. Plates: polished house/printer/
backyard/pub + generated clean weather/climate/ecoflow/lights,
1600px jpg in drawable-nodpi (~2MB total). usesCleartextTraffic for
LAN http. Tests 544/544. Manual pipeline, apksigner OK, badging
2.13.0/code38. On-device confirmation pending Matthew (enter token
in HA Settings, check pages/glows/controls).

## v2.13.1 HA QR share/import (Dec 23, 2026)
Matthew: "Use QRs where applicable." HA Settings: Share QR
(fridgehub-ha-v1: payload, HA URL+token+poll, password warning,
copy code), Import QR via existing QrScanActivity (accepts both
prefixes), paste import, address-only QR (no token). Family setup
QR cfg allowlist extended with ha_url/ha_token/ha_poll_sec so one
SHARE SETUP provisions HA too; Recipe Box ignores. Strict decode:
allowlist, size cap, hostile fields dropped, poll clamped 5-300.
Never logged. Tests 552/552 (8 new HA QR incl. bitmap round-trip).
Badging 2.13.1/code39. v2.13.0 was committed but not released;
v2.13.1 is the release.

## v2.13.2 HA full-screen hidden side (Dec 23, 2026)
Matthew confirmed HA side should cover Fridge tab bar + ticker,
like a hidden side. HA overlay now mounts on the root FrameLayout
(both Duet and phone shells) full-screen above content/tabs/ticker;
screensaver overlay stays above HA (ticker still crawls under saver
per v2.11.1 rule, presence wake unchanged). Tap Fridge Hub button
in HA breadcrumb bar exits; showTab/exit remove overlay from parent.
Tests 552/552. Manual pipeline, apksigner OK, badging 2.13.2/code40.
Not on-device confirmed.

## v2.13.3 HA floaters point at devices (Dec 23, 2026)
Matthew: floaters must sit where designed in the mockup session,
pointing at the physical device/area, not a tidy row. Landscape HA
pages (Home/Printer/Backyard/Pub Shed/Climate/EcoFlow) now use an
absolute Stage over the plate with LeaderView leader lines + target
dots; portrait keeps stacked scroll. Home: Backyard left->yard,
Master over left long window (dark overlay, label only), Living over
porch picture window, Dining over right small window, Sensi right
->door; glows realigned to plate windows. Printer: Room Lights
upper-left, Machine Light above enclosure, Camera upper-right,
Layer/ETA right, long File lower-left leader to bed. Backyard:
Garden left->garden fence, Overhead center->shed-pavilion strand,
Pool right->right fence, Pub Shed->shed, Pool Temp->pool water,
temp+moon plain upper-right. Pub Shed: Bar #1 upper-left->neons,
Overhead upper-right->right strand corner, Bar #2 right->bottle
sign, Bar Wall RGB lower-left->strip under TV (animated strip
realigned to plate). Climate center Sensi + bottom row, outdoor
plain upper-right; EcoFlow cards around unit leaders to
display/outlets. Weather/Lights grids unchanged. Breadcrumb, bottom
nav, full-screen hidden side unchanged. Tests 552/552. Manual
pipeline, apksigner OK, badging 2.13.3/code41. Positions approximate
until Matthew photos; not on-device confirmed.

## v2.14.0 HA themes + TEST effects (Dec 23, 2026)
Matthew picked 9 favorite styles driving home; complete theme
redesign of the HA side. Themes: Original, Frank Miller, Dr Seuss,
Minecraft, Christmas, Fortnite, Silkscreen, Fallout, H.R. Giger,
Borderlands. Each theme = 8 clean plates (Home/Backyard/Pub Shed/
Printer/Weather/EcoFlow/Climate/Lights, 1600x900 webp) + unique
card colors/borders/radius/type + tuned glow color/intensity +
restyled breadcrumb/bottom nav/leader lines. Glow/card/leader
coordinates unchanged. Picker in HA Settings (far right), persisted
ha_theme; first-run default Christmas (Dec 23, welcoming), Original
one tap away. TEST button in HA Settings cycles simulated dawn/day/
dusk/night, rain, snow, clear, window glows on/dim/off, porch light
on Home plate, tap/auto 3.5s, exit returns to Settings, no HA calls.
Fridge Hub side + its Settings untouched. No Live pill. Tests
551/552 (1 pre-existing date-expired NWS fixture). APK ~20MB with
72 plates. Not on-device confirmed.

## v2.14.1 HA polish pass (Dec 23, 2026, Matthew Duet photos)
Matthew: bottom bar rough, cards/pills janky, backyard muddy all
themes, glows lit when off, Printer card tap -> Dinner/Shopping,
Fridge tab bar persistent under HA, remove HA button from
Calendar page only. Root cause tap bugs: HaView/overlay/cards were
not clickable, so touches fell through to Fridge tabs underneath;
summary cards also had no click handlers. Fix: HaView+overlay+root+
cards consume touches, summary cards open Lights/EcoFlow/Printer.
Pills: killed Android 88dp min-width (giant pale pills truncating
labels, Sensi Hea/Coo); compact custom switch (track/knob/On-Off)
on control cards with state subtext; near-opaque gradient cards,
hairline border, elevation; slim bottom tab bar (solid, hairline,
accent indicator, no pills); labels shortened (Garden Fence, Pool
Fence, Overhead Strings), wider backyard cards. Off-state: dark
shades over windows/neons/enclosure/fence lines + drawn unlit
strand bulbs; on-state warm glow + lit strand bulbs. Plates
desaturated 0.84 in-app. Backyard plates: image-gen regeneration
failed repeatedly (internal error, 11 attempts) so all 10 plates
(Original+9 themes) got a cleanup grade instead (soften HDR
crunch, desaturate, suppress baked orange glow) in
ha-house/themes/polish-backyard/; true regen still wanted when
image service recovers. HA button removed from Duet Calendar
header only. Tests 551/552 (pre-existing NWS fixture). Not
on-device confirmed.

## v2.15.0 new plates + dynamic glow/weather (Dec 23, 2026 evening)
Matthew blessed redrawn base plates (front/backyard v3/pub shed v2,
TV dark) + 27 derived theme plates ("look a TON better"), directed
dynamic glow states + weather routines. Home/Backyard/PubShed plates
replaced Original+9 themes; all switchable lighting OFF/unlit in
art, glow overlay-only, darkening masks DELETED (visible rectangles).
Dynamic engine in BgFrame: animated fade values persist across
polls, feathered window fill by dimmer, strand bulbs on physical
runs (garden left fence, pool right fence, overhead shed-pavilion;
pub top-edge small bulbs only) with per-bulb variance/twinkle/wind
sway, neon strike-flicker + hum shimmer, RGB flow in HA color/
brightness, porch dusk/dawn pool, printer scan sweep, EcoFlow/
furnace/condenser fades. Weather routine: sky tint + sun/moon by
sun.sun elevation/azimuth + computed moon phase, rain/snow particles
by station rate + wind slant, fog by humidity/dewpoint spread,
rare lightning on storm condition; station wins, weather.home
condition only. Weather page cardless text/imagery, forecast via
weather.get_forecasts return_response (weather.home has no forecast
attribute; verified live Dec 23), omitted if absent, no error text.
TEST expanded 11 states incl backyard strands + pub neon/RGB.
Fridge tab bar slimmed like HA bottom menu (indicator over selected,
both shells); HA bottom highlight bug fixed (none on Home/Backyard/
Pub Shed). Desaturation grade removed. Tests 551/552 (pre-existing
NWS fixture). Not on-device confirmed.
v2.15.1/code45 same evening: glow/strand/neon/RGB coordinates
corrected to grid-verified plate positions; supersedes v2.15.0.

## v2.15.2/code46 walkthrough fix pass (Dec 23, 2026 evening)
Matthew walked v2.15.1 on Duet, "Build away". Fixes: (1) strand
coords re-traced on dark bulbs of blessed plates + BgFrame now
maps plate-normalized coords through CENTER_CROP (drift root
cause); overhead = shed-to-pavilion sag. (2) Pub overhead was ONE
polyline joining left+right edge segments, interpolating bulbs
across entire shed top -- now two separate edge strands.
(3) Neon glow: rect fills + outline stroke deleted; elliptical
radial falloff blobs + soft core only, no boxy masks.
(4) Moon textured (limb shading, craters, soft phase shadow);
crescent icon eliminated everywhere. (5) Rain thinner/longer/
translucent varied; snow softer. (6) Climate lower row -> slim
menu bar like HA bottom menu; Fan On/Auto/Off uncropped.
(7) Printer lower row -> menu bar exact order Progress, ETA,
Filament type (type only), Nozzle temp, Bed temp, Status; ETA
side card removed; spool windings tinted from IFS color attrs
(sensor.ad5x_ifs_slot_N color=#RRGGBB, verified live), slots
1-4 CCW from upper left, Empty = dark. Hologram kept.
(8) ALL screensavers full-screen: saver overlay 76dp ticker
bottom margin removed, bringToFront above HA side.
(9) Weather ink always white on dark scrim (theme remap made
Frank Miller/Dr Seuss unreadable); layout unchanged.
EcoFlow plate + HA bottom menu untouched. Tests 552/552.
Not on-device confirmed.

## v2.15.3/code47 walkthrough fix pass 2 (Dec 23, 2026 evening)
Matthew walked v2.15.2, "Build away!". (1) Strands re-traced on
dark bulbs with labeled grid + composite verify: garden/pool lit
bulbs seated on dark bulb centers (were floating above fence
rails); overhead = TWO runs shed corners -> gazebo corners
(endpoints on structure corners, arcs over patio; plate dark
strand is a single sag between trees -- overlay follows physical
truth, plate unchanged); pub top edge strands seated on black
strand, extent unchanged. (2) Neon glow cranked (radial alpha
0.50->0.88, core 0.28->0.45, radius 0.72->0.85), coords
grid-traced, colors: Miller Lite blue, IC Light yellow (shield +
LIGHT), bottle yellow-orange (was blue). No boxes. (3) Moon/sun
only Climate/Home/Backyard/Weather (+TEST); Climate moon moved
left (fx 0.10). Root cause: sunElev persisted across pages.
(4) Printer plates all 10 themes: spool windings neutralized
grey/white (feathered ellipse grayscale+lift), tint seated on
bands slots 1-4 CCW upper left, alpha 0.82. (5) Printer menu
row full-bleed entire screen width (placeFull); Filament type =
active material only via sensor.ad5x_ifs_material_en_impresion
("Slot 2 / PLA / #FFFFFF" verified live). (6) Home Lights on /
EcoFlow / Printer summary -> menu row like bottom bar, full
width, cells still navigate. (7) Split-Flap columns/fonts
rebalanced (width-based u=w/160): full WED 16:30, DRAGONS
FUTSAL PRACTICE, WALMART PITTSBURGH MILLS fit untruncated.
Locked untouched: window glows, RGB strip, savers full-screen,
EcoFlow plate, Weather layout, HA bottom menu. Tests 553/554
(1 pre-existing date-expired NWS fixture). Not on-device
confirmed.

## v2.15.4/code48 walkthrough fix pass 3 (Dec 23, 2026 evening)
Matthew walked v2.15.3: "Really put your all in lining those
string lights up, and making it perfect." (1) Strand method
changed: bulb centers extracted from plate pixels
(visual-grounding detection on blessed base, garden 24 /
pool 15 / pub edges 7+6), drawStrands lights EACH center
exactly -- arc interpolation + hang offset deleted, sway
capped 1.5px. Composite proofs eyeballed:
~/workspace/ha-house/alignment-proof/. (2) Overhead: dark
strand redrawn on all 10 backyard plates as TWO
corner-to-corner runs (shed corners -> gazebo corners),
old single sag narrow-mask erased; lit bulbs = drawn dark
bulb centers. Base saved original-backyard-v4.webp.
(3) Neon glow dialed to middle (alpha .88->.40, radius
.85->.58, core .45->.20; Miller Lite blue / IC Light
yellow / bottle yellow-orange, bottle coords corrected).
(4) Bar-glow/overhead coupling: optimistic local toggle
state + immediate render, each switch drives only its own
glow instantly, no poll wait. (5) Spool tint recentered on
winding bands, translucent wash alpha .52 (texture shows),
not solid discs. Locked untouched: window glows, RGB,
savers, EcoFlow, Weather, bottom menu, moon pages, menu
rows, Split-Flap, Fallout. Tests 554/554. NOT on-device
confirmed.

## v2.15.5/code49 overhead orange-line correction (Dec 23, 2026 evening)
Matthew annotated screenshot: overhead SHOULD be exactly where
he drew two ORANGE LINES -- two SHORT near-horizontal runs in
the GAP between shed and gazebo at eave height, much lower/
shorter than v2.15.4 above-roof corner runs. Garden + Pool
"look a lot better" -- untouched. Orange lines template-mapped
to plate coords: far run (0.564,0.600)->(0.658,0.600), near
run (0.548,0.620)->(0.626,0.633), slight sag, 6 dark teardrop
bulbs each. All 10 backyard plates: above-roof strand removed
(image-edit band composite y.47-.595 feathered, rest of plate
pixel-preserved), new dark strands drawn exact, lit overlay
points = drawn bulb centers (STR_OVER_A/B). Base saved
original-backyard-v5.webp; redo-themes sources updated.
Proofs: alignment-proof/backyard-orange-lines-compare.png
(Matthew annotated vs new lit, same crop) +
backyard-original-lit-v2155.png. Locked untouched: garden/
pool strands, windows, RGB, neon dial, decoupled toggles,
spools, moon, menus, savers, Weather, EcoFlow, Fallout.
Tests 554/554. NOT on-device confirmed.

## v2.15.6/code50 photo-mask pub signs + markup backyard (Dec 23, 2026 late night)
Matthew approved pub mockup v5 ("Looks like a winner") and the
backyard markup mockup ("Backyard looks good too, shed front
looks tolerable"). (1) PUB: lit signs are now PHOTO MASKS cut
from his own lit-sign photos (mask PNGs + premultiplied-blur
halos bundled as drawables, BgFrame kind 3): Miller Lite FULL
sign incl. underline swoosh at his blue-trace bbox
(.324,.169,.076x.100); I.C. Light at yellow marks, clipped by
door frame at top (y>=.111); bottle at green marks, clipped
by door frame at right (x<=.7175). Neon strike flicker kept.
(2) Pub plates: diagonal festoon strands (unused) removed on
all 10 -- Original = approved cleaned preview + nitpick polish
(left post-top smudge, right sky specks), base
original-pubshed-v3.webp; themes = gradient/detail band fill
(fallout left corner wholesale sky/canopy patch). Pub overhead
overlay = ONLY the plate's real roof-edge eave strand
(STR_PUB_EAVE, 25 centers read off cleaned plate); corner-sag
overlays STR_PUB_L/R deleted. (3) BACKYARD: strand paths from
Matthew's markup extraction (his annotated plate, color-class
1:1): Garden purple 22 bulbs x.201-.543 y.736->.684; Overhead
blue two runs 8+6 in shed-gazebo gap; Pool yellow 11 bulbs
from x.826 (unmarked gazebo stretch stays dark). Green-box
shed front now PLATE-LEVEL on all 10 backyard plates: each
theme's own pub facade warped into the quad, brightness +
softness matched, feathered (base original-backyard-v6.webp).
Home plate/windows/glows untouched; RGB, spools, moon, menus,
Weather, EcoFlow, Fallout label, fridge side locked.
Proofs: alignment-proof/pub-v2156-lit.png,
backyard-v2156-lit.png. Tests 553/554 (1 pre-existing
date-expired NWS fixture, same as v2.15.3 baseline).
NOT on-device confirmed.

## v2.15.7/code51 — Dec 24 on-device fix pass (Dec 24, 2026)

All 8 items from Matthew's Duet tap-test of v2.15.6:

1. PRINTER ROW CROPPED: values were raw state strings in
   fixed 6-across cells. New pure-logic HaFmt: shortEta
   ("02h 21m 25s / 04h 00m 56s" -> "02h 21m"), shortTemp
   ("220.12 / 220.0" -> "220°/220°", single "54.91" -> "55°C");
   menuCell values now native-autosize shrink-to-fit
   (12-21sp) so nothing truncates at Duet width.
2. CLIMATE ROW: was place()d at 0.92 width starting x~0.005
   (stopped ~7.5% short right). Now placeFull() full-bleed,
   identical treatment to the Printer row; FAN buttons live
   inside the row view, still tappable.
3. SUN/MOON SKY MASK: 40 per-theme x per-page silhouette
   masks (skymask_<theme>_<page>.png, 400x225, ~100KB total)
   for Home/Climate/Backyard/Weather, segmented from each
   plate (skyline walk); themes whose segmentation diverged
   fall back to the Original mask. drawSunMoon renders the
   disc into a saveLayer and DST_IN-clips it with the mask
   mapped through the same cover-crop transform, so the
   disc passes BEHIND canopy/roofline/chimney; any failure
   falls back to the unclipped disc. Daytime disc redrawn
   as a warm golden sun (255,246,205 core -> 255,183,64 rim,
   255,196,92 halo); the pale cream disc read as a moon.
   NOTE: Climate's moon spot (fx 0.10) is over the indoor
   furnace wall on that plate, so the moon is now masked
   out there; Climate sun shows only when azimuth puts it
   over the right-side outdoor sky.
4+7. BACKYARD STRANDS: v2.15.6 points were Matthew's
   markup STROKE samples (evenly spaced, riding the wire) --
   that's why orbs sat on the line. Re-extracted per-bulb
   hanging-fixture centers (glass head at socket-drop
   bottom) from original-backyard-v6.webp via visual
   grounding; now in HaFmt: Garden 18, Pool 21
   (perspective-spaced), Overhead far 6 + near 6 seated in
   the shed-gazebo gap at eave height (locked v2.15.5 runs:
   far (0.564,0.600)->(0.658,0.600), near
   (0.548,0.620)->(0.626,0.633)) -- nothing lit across the
   shed top. Proofs: alignment-proof/backyard-v2157-lit.png
   + overhead/garden/pool crops, eyeballed: every orb on a
   fixture.
5. PUB SHED CRASH (Bar Lights #1): BgFrame decoded ~26MB
   of mask PNGs lazily mid-draw; OOM is an Error and escaped
   render()'s Exception catch -> process death + crash loop
   on re-entry. Masks downscaled to ~2x display size
   (miller 322x254, ic_light 440x346, ic_bottle 128x415,
   +halos): decoded total 25.9MB -> 2.19MB. ensureMasks()
   decodes during render() construction inside its
   try/catch, catches Throwable, sets maskFailed; kind-3
   draw wrapped in catch(Throwable) -> permanent fallback
   to the pre-v2.15.6 kind-2 neon glow (drawNeon extracted,
   shared). Settings TEST cycle uses the same guarded path.
   Bar Lights #2 appearance untouched (same mask, smaller
   decode). No uncaught Error can escape the draw pass now.
6. MASTER BEDROOM card: "Window dark" subtitle removed;
   title only. Glow behavior unchanged.
8. CALENDAR ADD EVENT (fridge side): orange "+" FAB
   (bottom-right of the TODAY/selected-day box, FrameLayout
   wrap around the rail). Form (FridgeDialog, add-shift
   styling): title (required, no shift default), date
   steppers, location, notes, start/end wheels, Invite
   Kelly checkbox + email (shared shift_invite_email pref).
   Saves through the SAME addShift Apps Script action
   (ShiftEntry/GoogleSheets addParams overload carries the
   notes as description; Code.gs unchanged -- addShift_
   already accepted description). Target calendar = the
   shift calendar pref. Not-connected state shows an inline
   message in the form and disables SAVE.

Locked areas untouched: Home art/glows, RGB strip,
EcoFlow, Weather layout, HA bottom menu, pub plates,
Bar #2 appearance, fridge screens except the + button.
Tests: TestFridge 589/589 (554 baseline incl. the NWS
fixture passing today + 35 new: HaFmt formatting, strand
geometry/monotonicity/gap bounds, mask PNG dims + decoded
total < 3.5MB, all 40 sky masks + alpha samples, addParams
description overload) + Code.gs 70/70. Manual pipeline,
apksigner OK, badging 2.15.7/code51, APK 23,155,668 bytes.
NOT on-device confirmed.
