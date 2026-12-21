/**
 * Fridge Hub — Google Apps Script backend for the shared Sheet.
 *
 * This script is BOUND to the shared Google Sheet (Extensions > Apps Script
 * from inside the sheet), so it always edits that sheet. It is deployed as
 * a Web App ("Execute as: Me", "Who has access: Anyone") and the Fridge Hub
 * tablet talks to the deployment's /exec URL.
 *
 * The token below is the ONLY gate: anyone who has both the /exec URL and
 * this token can read/change the shopping list and dinner menu AND add or
 * delete "Keegan — Walmart" shift events on your calendar (v2.4.0). Pick a
 * secret word (not a password you use elsewhere), set it here, and enter
 * the same word in Fridge Hub Settings. Keep both private.
 *
 * Your household does not need any of this — they just edit the Sheet directly.
 *
 * Sheet layout (tabs/headers/day rows are created automatically if missing):
 *   "Shopping": A=item, B=done (TRUE/FALSE), C=added-by   (row 1 = header)
 *   "Dinner":   A=day (Mon..Sun), B=menu text             (rows 2-8)
 *
 * All actions are GET with query parameters (Apps Script answers with a
 * 302 redirect, which breaks POST bodies on old Android; GET-with-params
 * is the pragmatic route for a grocery list):
 *   ?token=T&action=get
 *   ?token=T&action=add&item=Milk&by=Fridge
 *   ?token=T&action=toggle&row=3&done=TRUE&item=Milk   (item optional check)
 *   ?token=T&action=clear                              (delete checked rows)
 *   ?token=T&action=dinner&day=Mon&menu=Tacos
 *   ?token=T&action=addShift&title=Keegan — Walmart&start=<ISO UTC>&end=<ISO UTC>
 *        &location=Walmart Pittsburgh Mills&calendar=        (blank = primary)
 *        &inviteEmail=kelly@example.com&sendInvites=true
 *        (inviteEmail comes from Fridge Hub Settings on the tablet; if it
 *         is blank, the SHIFT_INVITE_EMAIL script property is used instead.
 *         Set that in Apps Script > Project Settings > Script properties
 *         if you prefer — never hardcode a real address in shared code.)
 *   ?token=T&action=deleteShift&eventId=<id>                 (exact, preferred)
 *   ?token=T&action=deleteShift&title=...&start=<ISO UTC>&calendar=
 *        (fallback: one event matching title + start within 2 minutes)
 * Every response is JSON: {"ok":true,...} or {"ok":false,"error":"..."}.
 *
 * Calendar shifts (v2.4.0): the tablet's iCal feeds are read-only, so
 * Keegan's Work "tap a day, spin the time wheels" writes go through this
 * script instead — it runs as you, so CalendarApp can create/delete the
 * event on your real calendar. calendar= blank or "primary" means your
 * default calendar; otherwise pass a calendar ID or exact calendar name.
 * After pasting this version you MUST redeploy as a NEW VERSION
 * (Deploy > Manage deployments > pencil > Version: New version) and
 * approve the Calendar permission Google asks for, or the live web app
 * keeps running the old code and shift actions answer "Unknown action".
 * Keep TOKEN below set to the SAME secret word as before.
 */

// ==== EDIT THIS: your secret word. Same word goes in Fridge Hub Settings. ====
var TOKEN = 'CHANGE-ME-to-a-secret-word';

var DAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

function doGet(e) {
  return handle_(e);
}

function handle_(e) {
  var p = (e && e.parameter) || {};
  try {
    if (TOKEN === 'CHANGE-ME-to-a-secret-word') {
      return json_({ ok: false, error: 'Set TOKEN at the top of Code.gs first, then redeploy as a new version.' });
    }
    if (!p.token || p.token !== TOKEN) {
      return json_({ ok: false, error: 'Bad token — check the token in Fridge Hub Settings matches Code.gs.' });
    }

    // Serialize everything: tab creation and row edits must not race
    // (fridge polling vs. someone typing in the sheet vs. a tap to check off).
    var lock = LockService.getScriptLock();
    lock.waitLock(10000);
    try {
      var ss = SpreadsheetApp.getActiveSpreadsheet();
      var shopping = ensureShopping_(ss);
      var dinner = ensureDinner_(ss);
      var action = p.action || 'get';

      if (action === 'get') {
        return json_({
          ok: true,
          shopping: readShopping_(shopping),
          dinner: readDinner_(dinner)
        });
      }
      if (action === 'add') return json_(addItem_(shopping, p));
      if (action === 'toggle') return json_(toggleItem_(shopping, p));
      if (action === 'clear') return json_(clearDone_(shopping));
      if (action === 'dinner') return json_(writeDinner_(dinner, p));
      if (action === 'addShift') return json_(addShift_(p));
      if (action === 'deleteShift') return json_(deleteShift_(p));
      return json_({ ok: false, error: 'Unknown action: ' + action });
    } finally {
      lock.releaseLock();
    }
  } catch (err) {
    return json_({ ok: false, error: String(err && err.message ? err.message : err) });
  }
}

function json_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

// ---------- tab setup (auto-create) ----------

function ensureShopping_(ss) {
  var sh = ss.getSheetByName('Shopping');
  if (!sh) sh = ss.insertSheet('Shopping');
  if (String(sh.getRange(1, 1).getValue()).trim() === '') {
    sh.getRange(1, 1, 1, 3).setValues([['Item', 'Done', 'Added by']]);
  }
  return sh;
}

function ensureDinner_(ss) {
  var sh = ss.getSheetByName('Dinner');
  if (!sh) sh = ss.insertSheet('Dinner');
  if (String(sh.getRange(1, 1).getValue()).trim() === '') {
    sh.getRange(1, 1, 1, 2).setValues([['Day', 'Menu']]);
  }
  // Make sure rows 2-8 are Mon..Sun (fill gaps only; never touch menus).
  var days = sh.getRange(2, 1, 7, 1).getValues();
  for (var i = 0; i < 7; i++) {
    if (String(days[i][0]).trim() !== DAYS[i]) {
      sh.getRange(i + 2, 1).setValue(DAYS[i]);
    }
  }
  return sh;
}

// ---------- shopping ----------

function isDone_(v) {
  if (v === true) return true; // someone ticked a real checkbox cell
  var s = String(v).trim().toLowerCase();
  return s === 'true' || s === 'x' || s === '✓' || s === '1' || s === 'yes';
}

function readShopping_(sh) {
  var last = sh.getLastRow();
  var out = [];
  if (last < 2) return out;
  var vals = sh.getRange(2, 1, last - 1, 3).getValues();
  for (var i = 0; i < vals.length; i++) {
    var title = String(vals[i][0]).trim();
    if (title === '') continue;
    out.push({
      row: i + 2, // 1-based sheet row, so toggle can target it
      item: title,
      done: isDone_(vals[i][1]),
      by: String(vals[i][2]).trim()
    });
  }
  return out;
}

function addItem_(sh, p) {
  var item = String(p.item || '').trim();
  if (item === '') return { ok: false, error: 'Missing item' };
  var by = String(p.by || 'Fridge').trim() || 'Fridge';
  sh.appendRow([item, 'FALSE', by]);
  return { ok: true, row: sh.getLastRow(), item: item };
}

function toggleItem_(sh, p) {
  var row = parseInt(p.row, 10);
  if (!row || row < 2 || row > sh.getLastRow()) {
    return { ok: false, error: 'Row ' + p.row + ' no longer exists — refresh the list.' };
  }
  // If the caller says which item it thinks is on this row, verify before
  // writing, so a list edited by someone else in the meantime can't cause
  // the wrong item to be checked off.
  if (p.item) {
    var current = String(sh.getRange(row, 1).getValue()).trim();
    if (current !== String(p.item).trim()) {
      return { ok: false, error: 'List changed ("' + current + '" is on row ' + row + ') — refresh and try again.' };
    }
  }
  var done = isDone_(p.done) || String(p.done).toUpperCase() === 'TRUE';
  sh.getRange(row, 2).setValue(done ? 'TRUE' : 'FALSE');
  return { ok: true, row: row, done: done };
}

function clearDone_(sh) {
  var items = readShopping_(sh);
  var keep = [];
  var removed = 0;
  for (var i = 0; i < items.length; i++) {
    if (items[i].done) removed++;
    else keep.push([items[i].item, 'FALSE', items[i].by]);
  }
  var last = sh.getLastRow();
  if (last >= 2) sh.getRange(2, 1, last - 1, 3).clearContent();
  if (keep.length > 0) sh.getRange(2, 1, keep.length, 3).setValues(keep);
  return { ok: true, removed: removed, kept: keep.length };
}

// ---------- dinner ----------

function readDinner_(sh) {
  var vals = sh.getRange(2, 1, 7, 2).getValues();
  var byDay = {};
  for (var i = 0; i < vals.length; i++) {
    byDay[String(vals[i][0]).trim()] = String(vals[i][1]).trim();
  }
  var out = [];
  for (var d = 0; d < 7; d++) {
    out.push({ day: DAYS[d], menu: byDay[DAYS[d]] || '' });
  }
  return out;
}

function writeDinner_(sh, p) {
  var day = String(p.day || '').trim();
  var idx = DAYS.indexOf(day);
  if (idx < 0) return { ok: false, error: 'Bad day: ' + day + ' (use Mon..Sun)' };
  if (!('menu' in p)) return { ok: false, error: 'Missing menu' };
  var row = idx + 2; // ensureDinner_ lays out Mon=row2 .. Sun=row8
  sh.getRange(row, 1, 1, 2).setValues([[day, String(p.menu)]]);
  return { ok: true, day: day, menu: String(p.menu) };
}

// ---------- Keegan shifts -> Google Calendar (v2.4.0) ----------

/**
 * Resolve the target calendar: blank/"primary" = default calendar,
 * an ID (contains @, e.g. ...@group.calendar.google.com) via
 * getCalendarById, anything else treated as an exact calendar name.
 * Returns {cal: Calendar} or {error: "..."}.
 */
function resolveCalendar_(raw) {
  var name = String(raw || '').trim();
  if (name === '' || name.toLowerCase() === 'primary') {
    return { cal: CalendarApp.getDefaultCalendar() };
  }
  if (name.indexOf('@') >= 0) {
    var byId = CalendarApp.getCalendarById(name);
    if (byId) return { cal: byId };
    return { error: 'No calendar with ID "' + name + '" — check Fridge Hub '
        + 'Settings > Keegan shift calendar (blank = your primary calendar).' };
  }
  var byName = CalendarApp.getCalendarsByName(name);
  if (byName && byName.length > 0) return { cal: byName[0] };
  return { error: 'No calendar named "' + name + '" — check Fridge Hub '
      + 'Settings > Keegan shift calendar (blank = your primary calendar, '
      + 'or use the exact calendar name / ID).' };
}

function parseShiftDate_(raw, label) {
  var d = new Date(String(raw || ''));
  if (isNaN(d.getTime())) return { error: 'Bad ' + label + ' time: ' + raw };
  return { date: d };
}

function addShift_(p) {
  var title = String(p.title || '').trim() || 'Keegan — Walmart';
  var start = parseShiftDate_(p.start, 'start');
  if (start.error) return { ok: false, error: start.error };
  var end = parseShiftDate_(p.end, 'end');
  if (end.error) return { ok: false, error: end.error };
  if (end.date.getTime() <= start.date.getTime())
    return { ok: false, error: 'Shift end must be after its start.' };
  if (end.date.getTime() - start.date.getTime() > 24 * 3600000)
    return { ok: false, error: 'That shift is over 24 hours — check the times.' };
  var target = resolveCalendar_(p.calendar);
  if (target.error) return { ok: false, error: target.error };
  var options = {};
  var location = String(p.location || '').trim();
  if (location !== '') options.location = location;
  var description = String(p.description || '').trim();
  if (description !== '') options.description = description;
  // Invite a guest (whoever is in Settings) so the shift lands on her
  // phone too. Payload email wins; script property is the fallback.
  var invite = String(p.inviteEmail || '').trim();
  if (invite === '') {
    invite = String(PropertiesService.getScriptProperties()
        .getProperty('SHIFT_INVITE_EMAIL') || '').trim();
  }
  var invited = false;
  if (invite !== '') {
    if (invite.indexOf('@') < 1)
      return { ok: false, error: 'Invite email "' + invite + '" does not '
          + 'look like an email address — fix it in Fridge Hub Settings.' };
    options.guests = invite;
    options.sendInvites = String(p.sendInvites || 'true') !== 'false';
    invited = true;
  }
  var event = target.cal.createEvent(title, start.date, end.date, options);
  return {
    ok: true,
    eventId: event.getId(),
    invited: invited,
    calendarName: target.cal.getName(),
    title: title,
    start: start.date.toISOString(),
    end: end.date.toISOString()
  };
}

// NOTE: CalendarApp's deleteEvent() takes no sendInvites option, so a
// deleted shift disappears from the guest's calendar but Google may not
// send a cancellation email. (The Advanced Calendar service could, at
// the cost of extra setup — not worth it for a family fridge.)
function deleteShift_(p) {
  var target = resolveCalendar_(p.calendar);
  if (target.error) return { ok: false, error: target.error };
  var cal = target.cal;

  // Exact delete when the tablet stored the id from addShift.
  var eventId = String(p.eventId || '').trim();
  if (eventId !== '') {
    var byId = cal.getEventById(eventId);
    if (!byId)
      return { ok: false, error: 'That shift is already gone from "'
          + cal.getName() + '" (or it lives on a different calendar).' };
    var goneTitle = byId.getTitle();
    byId.deleteEvent();
    return { ok: true, deleted: 1, title: goneTitle,
             calendarName: cal.getName() };
  }

  // Fallback: title + start window. Refuse ambiguity rather than
  // deleting the wrong event.
  var title = String(p.title || '').trim();
  var start = parseShiftDate_(p.start, 'start');
  if (start.error) return { ok: false, error: start.error };
  var from = new Date(start.date.getTime() - 2 * 3600000);
  var to = new Date(start.date.getTime() + 2 * 3600000);
  var candidates = cal.getEvents(from, to);
  var matches = [];
  for (var i = 0; i < candidates.length; i++) {
    var ev = candidates[i];
    var sameTitle = ev.getTitle().trim().toLowerCase()
        === title.toLowerCase();
    var sameStart = Math.abs(ev.getStartTime().getTime()
        - start.date.getTime()) <= 2 * 60000;
    if (sameTitle && sameStart) matches.push(ev);
  }
  if (matches.length === 0)
    return { ok: false, error: 'No "' + title + '" shift found at that '
        + 'time on "' + cal.getName() + '" — it may already be deleted, '
        + 'or it lives on a different calendar than the one in Settings.' };
  if (matches.length > 1)
    return { ok: false, error: matches.length + ' matching shifts at that '
        + 'time — delete this one in Google Calendar so the wrong one '
        + 'isn\'t removed.' };
  matches[0].deleteEvent();
  return { ok: true, deleted: 1, title: title, calendarName: cal.getName() };
}
