/**
 * Fridge Hub — Google Apps Script backend for the shared Sheet.
 *
 * This script is BOUND to the shared Google Sheet (Extensions > Apps Script
 * from inside the sheet), so it always edits that sheet. It is deployed as
 * a Web App ("Execute as: Me", "Who has access: Anyone") and the Fridge Hub
 * tablet talks to the deployment's /exec URL.
 *
 * The token below is the ONLY gate: anyone who has both the /exec URL and
 * this token can read/change the shopping list and dinner menu, sync the
 * shared Recipe Box cookbook, AND add or delete "Keegan — Walmart" shift
 * events on your calendar (v2.4.0). Pick a secret word (not a password you
 * use elsewhere), set it here, and enter the same word in Fridge Hub
 * Settings (and Recipe Box Settings on each phone/tablet). Keep both private.
 *
 * Kelly does not need any of this for shopping/dinner — she just edits the
 * Sheet directly. For shared recipes she installs Recipe Box, connects it
 * with the same URL + token, and sets "Your name" to Kelly.
 *
 * Sheet layout (tabs/headers/day rows are created automatically if missing):
 *   "Shopping": A=item, B=done (TRUE/FALSE), C=added-by   (row 1 = header)
 *   "Dinner":   A=day (Mon..Sun), B=menu text, C=entries JSON,
 *               D=Notes (cooking instructions for that day; rows 2-8.
 *               These are persistent Mon-Sun slots with NO week/date
 *               key: nothing auto-clears or overwrites them when a new
 *               week starts — a day stays until someone edits it,
 *               clears it, or runs dinnerClearWeek;
 *               a day is a LIST of entries {name, recipeId?} — e.g. a
 *               linked recipe plus a manual side. B holds the entry
 *               names joined " + " so Kelly can read/edit it directly
 *               in the Sheet; C holds the JSON array string and is
 *               authoritative when present/parseable. Kelly hand-editing
 *               B: if B no longer matches the joined C names, B wins —
 *               it is split on " + " into manual entries, preserving a
 *               recipeId only where a name still matches a C entry
 *               (exact, then case-insensitive; each id used once).
 *               Legacy sheets: C as a plain recipeId (pre-v2.6) still
 *               reads as one linked entry named by the whole B text.)
 *   "Recipes":  A=id (UUID), B=owner, C=updatedAt (epoch ms),
 *               D=deleted (TRUE/FALSE tombstone), E=json (full recipe card
 *               as a JSON string; favorites/notes/cooked are shared)
 *
 * Shopping/dinner/shift actions are GET with query parameters (Apps Script
 * answers with a 302 redirect, which breaks POST bodies on old Android;
 * GET-with-params is the pragmatic route for a grocery list). Recipe
 * upsert/delete accept GET too, but Recipe Box sends them as POST form
 * fields because a full recipe JSON can exceed safe URL length; the client
 * follows the 302 with a GET to collect the JSON result (the POST has
 * already run by then). A JSON request body is also accepted for POST.
 *   ?token=T&action=get
 *   ?token=T&action=add&item=Milk&by=Fridge
 *   ?token=T&action=toggle&row=3&done=TRUE&item=Milk   (item optional check)
 *   ?token=T&action=clear                              (delete checked rows)
 *   ?token=T&action=dinnerEntries&day=Mon&entries=<JSON array string>
 *        entries = [{"name":"Tacos","recipeId":"<uuid>"},
 *                   {"name":"Spanish rice"}]  (recipeId optional/""
 *        = manual entry). Writes B = names joined " + " and
 *        C = the JSON array; an empty array clears both B and C.
 *        Accepted as GET params, POST form fields, or a JSON body
 *        (entries as an actual array), like the recipe actions.
 *        dinner/dinnerEntries writes touch B+C only and PRESERVE D.
 *   ?token=T&action=dinnerNotes&day=Mon&notes=<cooking instructions>
 *        Writes column D only (B/C untouched); empty/blank notes
 *        clears D only. GET params, POST form, or JSON body.
 *        Returns {ok, day, notes}.
 *   ?token=T&action=dinnerClearWeek
 *        Clears B+C+D on all 7 day rows (A day labels kept) — the
 *        manual "start a fresh week" button. Returns {ok}.
 *   ?token=T&action=dinner&day=Mon&menu=Tacos&recipeId=<uuid or "">
 *   ?token=T&action=dinnerSet&day=Mon&menu=Tacos&recipeId=<uuid or "">
 *        (dinnerSet is an alias of dinner; legacy single-entry write:
 *         sets ONE entry {name:menu, recipeId}, B/C kept consistent.
 *         recipeId present = set/clear the link; recipeId ABSENT =
 *         preserve the stored link only when the day currently holds
 *         exactly one entry, so old menu-only clients don't destroy a
 *         single link — and never smear one link from a multi-entry
 *         day onto a replacement menu.)
 *   action=get dinner rows: {day, menu (joined " + "), recipeId (first
 *        linked entry's id or "", for old clients), entries:[{name,
 *        recipeId}], notes (column D text, "" when none)}.
 *   ?token=T&action=recipesList[&since=<epoch ms>]
 *        -> {ok, recipes:[{id,owner,updatedAt,deleted,title,json}]}
 *           json is a STRING holding the full card; tombstones included.
 *   action=recipeUpsert&id=<uuid>&owner=<name>&updatedAt=<epoch ms>
 *        &json=<full card JSON string>
 *        First writer claims ownership; later upserts by anyone may edit
 *        (favorites/notes/cooked/content) but the stored owner is always
 *        preserved. Last-write-wins on updatedAt: a stale upsert returns
 *        {ok:true, applied:false, reason:"stale", recipe:{...stored row}}.
 *   action=recipeDelete&id=<uuid>&owner=<name>&updatedAt=<epoch ms>
 *        Tombstone delete. Only the stored owner may delete: a mismatched
 *        owner returns {ok:true, applied:false, reason:"owner_mismatch",
 *        error:"Only <owner> can delete...", recipe:{...stored row}} and
 *        nothing changes. Deleting an unknown id creates a tombstone.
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

// POST exists for recipeUpsert/recipeDelete: a full recipe JSON string is
// too big for a safe GET URL. Form fields land in e.parameter exactly like
// query params; a JSON body is merged in too. Apps Script answers POST
// with a 302 — clients follow it with a GET to read the JSON result.
function doPost(e) {
  return handle_(e);
}

function handle_(e) {
  var p = {};
  var raw = (e && e.parameter) || {};
  for (var k in raw) p[k] = raw[k];
  if (e && e.postData && e.postData.contents
      && String(e.postData.type || '').indexOf('json') >= 0) {
    try {
      var body = JSON.parse(e.postData.contents);
      for (var bk in body) if (!(bk in p)) p[bk] = body[bk];
    } catch (ignored) { /* fall through: token check will fail plainly */ }
  }
  try {
    if (TOKEN === 'CHANGE-ME-to-a-secret-word') {
      return json_({ ok: false, error: 'Set TOKEN at the top of Code.gs first, then redeploy as a new version.' });
    }
    if (!p.token || p.token !== TOKEN) {
      return json_({ ok: false, error: 'Bad token — check the token in Fridge Hub Settings matches Code.gs.' });
    }

    // Serialize everything: tab creation and row edits must not race
    // (fridge polling vs. Kelly typing in the sheet vs. a tap to check off).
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
      if (action === 'dinner' || action === 'dinnerSet')
        return json_(writeDinner_(dinner, p));
      if (action === 'dinnerEntries')
        return json_(writeDinnerEntries_(dinner, p));
      if (action === 'dinnerNotes')
        return json_(writeDinnerNotes_(dinner, p));
      if (action === 'dinnerClearWeek')
        return json_(clearDinnerWeek_(dinner));
      if (action === 'recipesList')
        return json_(listRecipes_(ensureRecipes_(ss), p));
      if (action === 'recipeUpsert')
        return json_(upsertRecipe_(ensureRecipes_(ss), p));
      if (action === 'recipeDelete')
        return json_(deleteRecipe_(ensureRecipes_(ss), p));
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
    sh.getRange(1, 1, 1, 4)
        .setValues([['Day', 'Menu', 'Entries (JSON)', 'Notes']]);
  } else {
    var cHead = String(sh.getRange(1, 3).getValue()).trim();
    if (cHead === '' || cHead === 'RecipeId') {
      // Pre-multi-entry sheet: column C now holds the entries JSON
      // array (a legacy plain recipeId in a data cell still reads
      // fine). Rename the header only; never touch A/B or data cells.
      sh.getRange(1, 3).setValue('Entries (JSON)');
    }
    if (String(sh.getRange(1, 4).getValue()).trim() === '') {
      // v2.6.1: column D holds per-day cooking notes. Header only;
      // never touch data cells.
      sh.getRange(1, 4).setValue('Notes');
    }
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
  if (v === true) return true; // Kelly ticked a real checkbox cell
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

// ---------- dinner (multi-entry, v2.6.0) ----------
//
// A dinner day is a LIST of entries {name, recipeId?}: a Recipe Box
// recipe, a manual side, leftovers — any mix, in order. Sheet cells:
//   B menu    = entry names joined " + " (human-readable; Kelly edits
//               this directly in the Sheet and it just works, below)
//   C entries = JSON array string of {name, recipeId}, authoritative
//               when present and parseable; "" when the day is empty.
// Legacy cells (pre-v2.6): C = a plain recipeId string. That reads as
// ONE linked entry named by the whole B text (B may itself contain
// " + " as part of one dish name, so it is never split in that case).
// With no C at all, a hand-typed B containing " + " splits into manual
// entries — that is how Kelly adds a second dish from the Sheet.
//
// Hand-edit rule (Kelly editing B directly): when C parses but B no
// longer equals the joined C names, B wins. B is split on " + " into
// manual entries; a recipeId is preserved only where a split name
// still matches a C entry's name (exact match first, then
// case-insensitive; each stored id is consumed at most once, so
// duplicate names don't duplicate links). Renaming a linked dish in B
// therefore unlinks it; reordering keeps links; clearing B clears the
// day even if C still holds entries. The next app write rewrites B/C
// consistently; reads never mutate the sheet.

function cleanDinnerEntries_(raw) {
  var out = [];
  if (!(raw instanceof Array)) return out;
  for (var i = 0; i < raw.length; i++) {
    var e = raw[i];
    var name = '', id = '';
    if (typeof e === 'string') {
      name = e.trim();
    } else if (e && typeof e === 'object') {
      name = String(e.name || e.menu || e.title || '').trim();
      id = String(e.recipeId || e.recipe_id || '').trim();
    }
    if (name === '') continue; // a link with no name is meaningless
    out.push({ name: name, recipeId: id });
  }
  return out;
}

function joinedDinnerNames_(entries) {
  var names = [];
  for (var i = 0; i < entries.length; i++) names.push(entries[i].name);
  return names.join(' + ');
}

function firstDinnerRecipeId_(entries) {
  for (var i = 0; i < entries.length; i++)
    if (entries[i].recipeId) return entries[i].recipeId;
  return '';
}

/** Parse a C cell as an entries JSON array; null if it isn't one
 *  (legacy plain recipeId, blank, or garbled JSON). */
function parseDinnerEntriesCell_(cell) {
  var text = String(cell || '').trim();
  if (text.charAt(0) !== '[') return null;
  try {
    var parsed = JSON.parse(text);
    if (parsed instanceof Array) return cleanDinnerEntries_(parsed);
  } catch (ignored) {}
  return null;
}

/** Split hand-edited B text on " + ", preserving ids by name match. */
function splitHandEditedMenu_(menu, storedEntries) {
  var pool = (storedEntries || []).slice();
  function takeId(name) {
    var i;
    for (i = 0; i < pool.length; i++) {
      if (pool[i].name === name) return pool.splice(i, 1)[0].recipeId;
    }
    var lower = name.toLowerCase();
    for (i = 0; i < pool.length; i++) {
      if (pool[i].name.toLowerCase() === lower)
        return pool.splice(i, 1)[0].recipeId;
    }
    return '';
  }
  var out = [];
  var parts = String(menu || '').split(' + ');
  for (var i = 0; i < parts.length; i++) {
    var name = parts[i].trim();
    if (name === '') continue;
    out.push({ name: name, recipeId: takeId(name) });
  }
  return out;
}

/** Entries for one day from its B (menu) and C (entries/id) cells. */
function dinnerEntriesFromCells_(menuCell, entriesCell) {
  var menu = String(menuCell || '').trim();
  var stored = parseDinnerEntriesCell_(entriesCell);
  if (stored !== null) {
    if (menu === joinedDinnerNames_(stored)) return stored;
    return splitHandEditedMenu_(menu, stored); // Kelly edited B: B wins
  }
  var legacyId = String(entriesCell || '').trim();
  if (legacyId !== '' && legacyId.charAt(0) !== '[') {
    // Legacy single link: whole B is the one entry's name.
    return menu === '' ? [] : [{ name: menu, recipeId: legacyId }];
  }
  // No usable C: hand-typed B, " + " separates manual entries.
  return splitHandEditedMenu_(menu, []);
}

function cleanDinnerNotes_(cell) {
  var notes = (cell === null || cell === undefined) ? '' : String(cell);
  return notes.trim() === '' ? '' : notes;
}

function dinnerWire_(day, entries, notes) {
  return {
    day: day,
    menu: joinedDinnerNames_(entries),
    recipeId: firstDinnerRecipeId_(entries),
    entries: entries,
    notes: cleanDinnerNotes_(notes)
  };
}

function readDinner_(sh) {
  var vals = sh.getRange(2, 1, 7, 4).getValues();
  var byDay = {};
  for (var i = 0; i < vals.length; i++) {
    byDay[String(vals[i][0]).trim()] = {
      entries: dinnerEntriesFromCells_(vals[i][1], vals[i][2]),
      notes: cleanDinnerNotes_(vals[i][3])
    };
  }
  var out = [];
  for (var d = 0; d < 7; d++) {
    var slot = byDay[DAYS[d]] || { entries: [], notes: '' };
    out.push(dinnerWire_(DAYS[d], slot.entries, slot.notes));
  }
  return out;
}

/** Write B (joined) + C (JSON) for a day; empty entries clear both.
 *  Column D (Notes) is deliberately NOT in this range, so editing or
 *  clearing a day's dishes never erases its cooking notes. */
function storeDinnerEntries_(sh, day, entries) {
  var row = DAYS.indexOf(day) + 2; // Mon=row2 .. Sun=row8
  var clean = cleanDinnerEntries_(entries);
  var notes = cleanDinnerNotes_(sh.getRange(row, 4).getValue());
  sh.getRange(row, 1, 1, 3).setValues([[
    day,
    joinedDinnerNames_(clean),
    clean.length > 0 ? JSON.stringify(clean) : ''
  ]]);
  var wire = dinnerWire_(day, clean, notes);
  wire.ok = true;
  return wire;
}

/**
 * Per-day cooking notes (v2.6.1): day + notes (GET param, POST form
 * field, or JSON body, like dinnerEntries). Writes column D only;
 * empty/blank notes clears D only — dishes in B/C are untouched.
 */
function writeDinnerNotes_(sh, p) {
  var day = dinnerDayIndex_(p);
  if (day === null)
    return { ok: false, error: 'Bad day: ' + p.day + ' (use Mon..Sun)' };
  if (!('notes' in p)) return { ok: false, error: 'Missing notes' };
  var notes = cleanDinnerNotes_(p.notes);
  sh.getRange(DAYS.indexOf(day) + 2, 4).setValue(notes);
  return { ok: true, day: day, notes: notes };
}

/**
 * Manual fresh-week reset (v2.6.1): clears B (menu) + C (entries) +
 * D (notes) on all 7 day rows, keeping the A day labels. Dinner days
 * are persistent Mon-Sun slots — this action (or editing each day)
 * is the ONLY way a week gets wiped; nothing auto-clears on Monday.
 */
function clearDinnerWeek_(sh) {
  var blank = [];
  for (var i = 0; i < 7; i++) blank.push(['', '', '']);
  sh.getRange(2, 2, 7, 3).setValues(blank);
  return { ok: true };
}

function dinnerDayIndex_(p) {
  var day = String(p.day || '').trim();
  return DAYS.indexOf(day) < 0 ? null : day;
}

/**
 * New multi-entry write: day + entries (JSON array string via GET/POST
 * form, or an actual array in a JSON body). Empty array clears the day.
 */
function writeDinnerEntries_(sh, p) {
  var day = dinnerDayIndex_(p);
  if (day === null)
    return { ok: false, error: 'Bad day: ' + p.day + ' (use Mon..Sun)' };
  var raw = ('entries' in p) ? p.entries : p.entriesJson;
  if (raw === undefined || raw === null)
    return { ok: false, error: 'Missing entries' };
  var entries = raw;
  if (typeof raw === 'string') {
    if (raw.trim() === '') entries = [];
    else {
      try { entries = JSON.parse(raw); } catch (e) {
        return { ok: false, error: 'entries is not valid JSON: ' + e.message };
      }
    }
  }
  if (!(entries instanceof Array))
    return { ok: false, error: 'entries must be a JSON array' };
  return storeDinnerEntries_(sh, day, entries);
}

/**
 * Legacy single-entry write (dinner / dinnerSet, old clients and
 * Recipe Box's one-recipe plan): sets ONE entry {name:menu, recipeId}
 * with B/C consistent. recipeId present (even "") sets/clears the
 * link; ABSENT preserves the stored link only when the day currently
 * holds exactly one entry (old menu-only clients keep their link;
 * a multi-entry day's links are never smeared onto a new menu).
 * A blank menu clears the day (both cells) either way.
 */
function writeDinner_(sh, p) {
  var day = dinnerDayIndex_(p);
  if (day === null)
    return { ok: false, error: 'Bad day: ' + p.day + ' (use Mon..Sun)' };
  if (!('menu' in p)) return { ok: false, error: 'Missing menu' };
  var menu = String(p.menu || '').trim();
  if (menu === '') return storeDinnerEntries_(sh, day, []);
  var recipeId;
  if ('recipeId' in p) {
    recipeId = String(p.recipeId || '').trim();
  } else {
    var row = DAYS.indexOf(day) + 2;
    var current = dinnerEntriesFromCells_(
        sh.getRange(row, 2).getValue(), sh.getRange(row, 3).getValue());
    recipeId = current.length === 1 ? current[0].recipeId : '';
  }
  return storeDinnerEntries_(sh, day, [{ name: menu, recipeId: recipeId }]);
}

// ---------- shared Recipe Box cookbook (Recipes tab) ----------
//
// One row per recipe id, tombstones kept forever (family scale; a kept
// tombstone is what stops a deleted card resurrecting from an old backup
// or a phone that was offline). Ownership is first-claim: whoever syncs a
// new id first owns it. Anyone with the token may EDIT any card — shared
// favorites/notes/cooked are the point — but only the owner may DELETE
// (or resurrect a tombstone), enforced here against the stored owner, not
// just hidden in the app UI. updatedAt is epoch ms, last-write-wins.

var RECIPE_JSON_MAX = 45000; // Sheets cells cap at 50,000 chars; stay under.

function ensureRecipes_(ss) {
  var sh = ss.getSheetByName('Recipes');
  if (!sh) sh = ss.insertSheet('Recipes');
  if (String(sh.getRange(1, 1).getValue()).trim() === '') {
    sh.getRange(1, 1, 1, 5)
        .setValues([['id', 'owner', 'updatedAt', 'deleted', 'json']]);
  }
  return sh;
}

function recipeRows_(sh) {
  var last = sh.getLastRow();
  var out = [];
  if (last < 2) return out;
  var vals = sh.getRange(2, 1, last - 1, 5).getValues();
  for (var i = 0; i < vals.length; i++) {
    var id = String(vals[i][0] || '').trim();
    if (id === '') continue;
    out.push({
      row: i + 2,
      id: id,
      owner: String(vals[i][1] || '').trim(),
      updatedAt: Number(vals[i][2]) || 0,
      deleted: isDone_(vals[i][3]),
      json: String(vals[i][4] || '')
    });
  }
  return out;
}

function findRecipe_(sh, id) {
  var rows = recipeRows_(sh);
  for (var i = 0; i < rows.length; i++)
    if (rows[i].id === id) return rows[i];
  return null;
}

/** Wire shape for one stored row. json stays a string; title is lifted out
 *  so the fridge can label a linked dinner without parsing the card. */
function recipeWire_(r) {
  var title = '';
  try { title = String(JSON.parse(r.json).title || ''); } catch (ignored) {}
  return {
    id: r.id, owner: r.owner, updatedAt: r.updatedAt,
    deleted: r.deleted, title: title, json: r.json
  };
}

function listRecipes_(sh, p) {
  var since = Number(p.since) || 0;
  var rows = recipeRows_(sh);
  var out = [];
  for (var i = 0; i < rows.length; i++) {
    if (since > 0 && rows[i].updatedAt <= since) continue;
    out.push(recipeWire_(rows[i]));
  }
  return { ok: true, recipes: out, count: out.length };
}

function sameOwner_(a, b) {
  return String(a || '').trim().toLowerCase()
      === String(b || '').trim().toLowerCase();
}

/**
 * Fit a recipe JSON string into one Sheets cell. Over RECIPE_JSON_MAX,
 * strip in order: long prose fields, then cap line lengths, then drop
 * instruction/ingredient tails, then truncate notes/title. Always returns
 * valid JSON; a stripped card carries _truncated:true so clients can say
 * so instead of silently losing text. `dirty` (a local-only flag) is
 * always removed before storage.
 */
function fitRecipeJson_(jsonText, id, owner, updatedAt, deleted) {
  var card;
  try { card = JSON.parse(jsonText); } catch (e) { card = null; }
  if (!card || typeof card !== 'object' || card instanceof Array) {
    return { error: 'Recipe json is not a JSON object.' };
  }
  card.id = id;
  card.owner = owner;
  card.updatedAt = updatedAt;
  card.deleted = deleted;
  delete card.dirty;
  var text = JSON.stringify(card);
  if (text.length <= RECIPE_JSON_MAX) return { json: text, truncated: false };

  card._truncated = true;
  var prose = ['description', 'summary', 'nutrition', 'keywords',
               'rating', 'category', 'cuisine', 'parseNote'];
  for (var i = 0; i < prose.length; i++) {
    delete card[prose[i]];
    text = JSON.stringify(card);
    if (text.length <= RECIPE_JSON_MAX) return { json: text, truncated: true };
  }
  var lists = ['instructions', 'ingredients', 'tags'];
  for (var cap = 500; cap >= 80; cap = Math.floor(cap / 2)) {
    for (var li = 0; li < lists.length; li++) {
      var arr = card[lists[li]];
      if (arr instanceof Array)
        for (var j = 0; j < arr.length; j++)
          if (String(arr[j]).length > cap)
            arr[j] = String(arr[j]).substring(0, cap);
    }
    text = JSON.stringify(card);
    if (text.length <= RECIPE_JSON_MAX) return { json: text, truncated: true };
  }
  // Drop tails (instructions first — ingredients are the shopping list).
  while (text.length > RECIPE_JSON_MAX) {
    var dropped = false;
    for (var di = 0; di < lists.length && !dropped; di++) {
      var darr = card[lists[di]];
      if (darr instanceof Array && darr.length > 1) {
        darr.pop();
        dropped = true;
      }
    }
    if (!dropped) break;
    text = JSON.stringify(card);
  }
  if (text.length <= RECIPE_JSON_MAX) return { json: text, truncated: true };
  var fields = ['notes', 'title', 'sourceUrl', 'imageUrl', 'author'];
  for (var fi = 0; fi < fields.length && text.length > RECIPE_JSON_MAX; fi++) {
    var v = String(card[fields[fi]] || '');
    var over = text.length - RECIPE_JSON_MAX;
    card[fields[fi]] = v.substring(0, Math.max(0, v.length - over - 8));
    text = JSON.stringify(card);
  }
  if (text.length > RECIPE_JSON_MAX) {
    // Last resort: a minimal tombstone-shaped card still syncs identity.
    card = { id: id, owner: owner, updatedAt: updatedAt, deleted: deleted,
             title: String(card.title || '').substring(0, 200),
             _truncated: true };
    text = JSON.stringify(card);
  }
  return { json: text, truncated: true };
}

function writeRecipeRow_(sh, existing, id, owner, updatedAt, deleted, jsonText) {
  var values = [[id, owner, updatedAt, deleted ? 'TRUE' : 'FALSE', jsonText]];
  if (existing) sh.getRange(existing.row, 1, 1, 5).setValues(values);
  else sh.appendRow(values[0]);
  return { row: existing ? existing.row : sh.getLastRow(), id: id,
           owner: owner, updatedAt: updatedAt, deleted: deleted,
           json: jsonText };
}

function upsertRecipe_(sh, p) {
  var id = String(p.id || '').trim();
  var jsonText = String(p.json || p.recipe || '');
  var card = null;
  try { card = JSON.parse(jsonText); } catch (ignored) {}
  if (id === '' && card) id = String(card.id || '').trim();
  if (id === '') return { ok: false, error: 'Missing recipe id' };
  if (!card) return { ok: false, error: 'Missing or unreadable recipe json' };
  var payloadOwner = String(p.owner || card.owner || '').trim();
  var updatedAt = Number(p.updatedAt || card.updatedAt) || 0;
  if (updatedAt <= 0) updatedAt = new Date().getTime();
  var deleted = ('deleted' in p) ? isDone_(p.deleted) : card.deleted === true;

  var existing = findRecipe_(sh, id);
  if (!existing) {
    // First claim: the first person to sync this id owns it. An ownerless
    // first claim is refused so a card never lands with nobody able to
    // delete it — the client asks for "Your name" before first sync.
    if (payloadOwner === '')
      return { ok: false, error: 'Set your name before syncing — the first '
          + 'person to sync a recipe owns it (only they can delete it).' };
    var fitNew = fitRecipeJson_(jsonText, id, payloadOwner, updatedAt, deleted);
    if (fitNew.error) return { ok: false, error: fitNew.error };
    var created = writeRecipeRow_(sh, null, id, payloadOwner, updatedAt,
                                  deleted, fitNew.json);
    return { ok: true, applied: true, claimed: true,
             truncated: fitNew.truncated, recipe: recipeWire_(created) };
  }

  // Anyone may edit; the stored owner is preserved no matter what the
  // payload claims. Changing the deleted state (delete OR resurrect) is
  // owner-only, same rule as recipeDelete.
  if (deleted !== existing.deleted && !sameOwner_(payloadOwner, existing.owner)) {
    return { ok: true, applied: false, reason: 'owner_mismatch',
      error: 'Only ' + existing.owner + ' can delete this recipe — '
          + existing.owner + ' added it.',
      recipe: recipeWire_(existing) };
  }
  if (updatedAt < existing.updatedAt
      || (updatedAt === existing.updatedAt
          && jsonText !== existing.json)) {
    // Last-write-wins; equal timestamps keep the first writer so two
    // phones editing in the same millisecond converge instead of flapping.
    return { ok: true, applied: false, reason: 'stale',
             recipe: recipeWire_(existing) };
  }
  var fit = fitRecipeJson_(jsonText, id, existing.owner, updatedAt, deleted);
  if (fit.error) return { ok: false, error: fit.error };
  var saved = writeRecipeRow_(sh, existing, id, existing.owner, updatedAt,
                              deleted, fit.json);
  return { ok: true, applied: true, claimed: false,
           truncated: fit.truncated, recipe: recipeWire_(saved) };
}

function deleteRecipe_(sh, p) {
  var id = String(p.id || '').trim();
  if (id === '') return { ok: false, error: 'Missing recipe id' };
  var payloadOwner = String(p.owner || '').trim();
  var updatedAt = Number(p.updatedAt) || new Date().getTime();
  var existing = findRecipe_(sh, id);

  if (!existing) {
    // Tombstone for a card the server never saw (e.g. deleted before its
    // first sync finished elsewhere) so it can't resurrect later.
    if (payloadOwner === '')
      return { ok: false, error: 'Set your name before syncing — only the '
          + 'person who added a recipe can delete it.' };
    var ghost = fitRecipeJson_(
        JSON.stringify({ id: id, title: String(p.title || '') }),
        id, payloadOwner, updatedAt, true);
    var made = writeRecipeRow_(sh, null, id, payloadOwner, updatedAt, true,
                               ghost.json);
    return { ok: true, applied: true, recipe: recipeWire_(made) };
  }
  if (!sameOwner_(payloadOwner, existing.owner)) {
    return { ok: true, applied: false, reason: 'owner_mismatch',
      error: 'Only ' + existing.owner + ' can delete this recipe — '
          + existing.owner + ' added it.',
      recipe: recipeWire_(existing) };
  }
  if (updatedAt < existing.updatedAt) {
    return { ok: true, applied: false, reason: 'stale',
             recipe: recipeWire_(existing) };
  }
  // Keep the full card JSON in the tombstone (title etc. still readable,
  // and an owner resurrect via upsert starts from real content).
  var card = null;
  try { card = JSON.parse(existing.json); } catch (ignored) {}
  if (!card) card = { id: id, title: '' };
  var fit = fitRecipeJson_(JSON.stringify(card), id, existing.owner,
                           updatedAt, true);
  var saved = writeRecipeRow_(sh, existing, id, existing.owner, updatedAt,
                              true, fit.json);
  return { ok: true, applied: true, recipe: recipeWire_(saved) };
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
  // Invite Kelly (or whoever is in Settings) so the shift lands on her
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
