/**
 * Fridge Hub — Google Apps Script backend for the shared Sheet.
 *
 * This script is BOUND to the shared Google Sheet (Extensions > Apps Script
 * from inside the sheet), so it always edits that sheet. It is deployed as
 * a Web App ("Execute as: Me", "Who has access: Anyone") and the Fridge Hub
 * tablet talks to the deployment's /exec URL.
 *
 * The token below is the ONLY gate: anyone who has both the /exec URL and
 * this token can read/change the shopping list and dinner menu. Pick a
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
 * Every response is JSON: {"ok":true,...} or {"ok":false,"error":"..."}.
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
