// Desktop tests for apps-script/Code.gs with mocked Apps Script services.
// Run: node tests/TestCodeGs.js   (from the fridge-hub project root)
// No Google account, no network: SpreadsheetApp/LockService/ContentService
// are in-memory fakes; CalendarApp is stubbed (shift actions untested here).
'use strict';
const fs = require('fs');
const path = require('path');
const vm = require('vm');

let pass = 0, fail = 0;
function check(name, ok, detail) {
  console.log((ok ? 'PASS ' : 'FAIL ') + name + ' — ' + (detail || ''));
  if (ok) pass++; else fail++;
}

// ---- in-memory Sheet fake: grid of cells, 1-based ranges ----
class FakeSheet {
  constructor(name) { this.name = name; this.grid = []; }
  cell(r, c) {
    while (this.grid.length < r) this.grid.push([]);
    const row = this.grid[r - 1];
    while (row.length < c) row.push('');
    return row;
  }
  getRange(r, c, nr, nc) {
    nr = nr || 1; nc = nc || 1;
    const self = this;
    return {
      getValue() { return self.cell(r, c)[c - 1]; },
      setValue(v) { self.cell(r, c)[c - 1] = v; },
      getValues() {
        const out = [];
        for (let i = 0; i < nr; i++) {
          const row = [];
          for (let j = 0; j < nc; j++) row.push(self.cell(r + i, c + j)[c + j - 1]);
          out.push(row);
        }
        return out;
      },
      setValues(vals) {
        for (let i = 0; i < vals.length; i++)
          for (let j = 0; j < vals[i].length; j++)
            self.cell(r + i, c + j)[c + j - 1] = vals[i][j];
      },
      clearContent() {
        for (let i = 0; i < nr; i++)
          for (let j = 0; j < nc; j++) self.cell(r + i, c + j)[c + j - 1] = '';
      },
    };
  }
  getLastRow() {
    let last = 0;
    this.grid.forEach((row, i) => {
      if (row.some(v => String(v).trim() !== '')) last = i + 1;
    });
    return last;
  }
  appendRow(vals) {
    const r = this.getLastRow() + 1;
    vals.forEach((v, j) => { this.cell(r, j + 1)[j] = v; });
  }
}
class FakeSpreadsheet {
  constructor() { this.sheets = {}; }
  getSheetByName(n) { return this.sheets[n] || null; }
  insertSheet(n) { const s = new FakeSheet(n); this.sheets[n] = s; return s; }
}

const ss = new FakeSpreadsheet();
// Pre-existing pre-recipe-link Dinner sheet (Day/Menu only, Mon planned).
const dinner0 = ss.insertSheet('Dinner');
dinner0.getRange(1, 1, 1, 2).setValues([['Day', 'Menu']]);
dinner0.getRange(2, 1, 1, 2).setValues([['Mon', 'Leftovers']]);

const sandbox = {
  console,
  SpreadsheetApp: { getActiveSpreadsheet: () => ss },
  LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
  ContentService: {
    MimeType: { JSON: 'application/json' },
    createTextOutput(text) {
      return { text, setMimeType() { return this; } };
    },
  },
  CalendarApp: {
    getDefaultCalendar: () => ({ getName: () => 'Primary' }),
    getCalendarById: () => null,
    getCalendarsByName: () => [],
  },
  PropertiesService: {
    getScriptProperties: () => ({ getProperty: () => null }),
  },
};
vm.createContext(sandbox);
const src = fs.readFileSync(
  path.join(__dirname, '..', 'apps-script', 'Code.gs'), 'utf8')
  .replace("var TOKEN = 'CHANGE-ME-to-a-secret-word';", "var TOKEN = 'test-token';");
vm.runInContext(src, sandbox);

function call(params, post) {
  const e = { parameter: Object.assign({ token: 'test-token' }, params) };
  const out = post ? sandbox.doPost(e) : sandbox.doGet(e);
  return JSON.parse(out.text);
}
function card(id, owner, updatedAt, extra) {
  return JSON.stringify(Object.assign({
    id, owner, updatedAt, deleted: false, title: 'Tacos ' + id,
    ingredients: ['1 lb beef'], instructions: ['Cook.'],
    favorite: false, notes: '', cookedCount: 0,
  }, extra || {}));
}

// ---- backward compat: shopping + dinner without recipeId ----
let r = call({ action: 'get' });
check('get ok, dinner 7 days', r.ok && r.dinner.length === 7, JSON.stringify(r.dinner[0]));
check('old Dinner gains recipeId ""', r.dinner[0].menu === 'Leftovers'
  && r.dinner[0].recipeId === '', JSON.stringify(r.dinner[0]));
check('Dinner header C = Entries (JSON)',
  ss.sheets.Dinner.getRange(1, 3).getValue() === 'Entries (JSON)', '');
check('legacy day entries synthesized',
  JSON.stringify(r.dinner[0].entries)
    === JSON.stringify([{ name: 'Leftovers', recipeId: '' }]),
  JSON.stringify(r.dinner[0].entries));
r = call({ action: 'add', item: 'Milk', by: 'Fridge' });
check('shopping add still works', r.ok && r.item === 'Milk', JSON.stringify(r));
r = call({ action: 'dinner', day: 'Tue', menu: 'Soup' }); // old client, no recipeId
check('old dinner write ok', r.ok && r.menu === 'Soup' && r.recipeId === '',
  JSON.stringify(r));

// ---- dinner recipeId: set, preserve-on-absent, clear-on-empty ----
r = call({ action: 'dinnerSet', day: 'Tue', menu: 'Tacos', recipeId: 'id-1' });
check('dinnerSet links recipe', r.ok && r.recipeId === 'id-1', JSON.stringify(r));
r = call({ action: 'dinner', day: 'Tue', menu: 'Tacos (spicy)' }); // absent
check('absent recipeId preserves link', r.ok && r.recipeId === 'id-1',
  JSON.stringify(r));
r = call({ action: 'get' });
check('get returns linked dinner', r.dinner[1].menu === 'Tacos (spicy)'
  && r.dinner[1].recipeId === 'id-1', JSON.stringify(r.dinner[1]));
r = call({ action: 'dinnerSet', day: 'Tue', menu: 'Pizza', recipeId: '' });
check('empty recipeId unlinks', r.ok && r.recipeId === '', JSON.stringify(r));


// ---- dinner multi-entry (v2.6.0): dinnerEntries write/read ----
const dinnerSheet = ss.sheets.Dinner;
function dinnerCells(row) { // row 2=Mon .. 8=Sun
  return dinnerSheet.getRange(row, 1, 1, 3).getValues()[0];
}
r = call({ action: 'dinnerEntries', day: 'Wed', entries: JSON.stringify([
  { name: 'Tacos', recipeId: 'id-9' },
  { name: 'Spanish rice', recipeId: '' },
  { name: 'Salad', recipeId: 'id-10' },
]) });
check('dinnerEntries multi write', r.ok
  && r.menu === 'Tacos + Spanish rice + Salad'
  && r.recipeId === 'id-9' && r.entries.length === 3
  && r.entries[1].recipeId === '', JSON.stringify(r));
check('B joined, C JSON authoritative',
  dinnerCells(4)[1] === 'Tacos + Spanish rice + Salad'
  && JSON.parse(dinnerCells(4)[2]).length === 3
  && JSON.parse(dinnerCells(4)[2])[2].recipeId === 'id-10',
  JSON.stringify(dinnerCells(4)));
r = call({ action: 'get' });
check('get returns multi entries + first-linked recipeId',
  r.dinner[2].entries.length === 3 && r.dinner[2].recipeId === 'id-9'
  && r.dinner[2].menu === 'Tacos + Spanish rice + Salad',
  JSON.stringify(r.dinner[2]));
r = call({ action: 'dinnerEntries', day: 'Thu', entries: JSON.stringify([
  { name: 'Rice' }, { name: 'Curry', recipeId: 'id-11' },
]) }, true); // POST form, like recipe actions
check('dinnerEntries POST form + first LINKED id (not first entry)',
  r.ok && r.recipeId === 'id-11' && r.entries[0].recipeId === '',
  JSON.stringify(r));
r = JSON.parse(sandbox.doPost({
  parameter: {},
  postData: { type: 'application/json', contents: JSON.stringify({
    token: 'test-token', action: 'dinnerEntries', day: 'Thu',
    entries: [{ name: 'Soup', recipeId: 'id-12' }, 'Bread'],
  }) },
}).text);
check('dinnerEntries JSON body array + string entry cleaned',
  r.ok && r.menu === 'Soup + Bread' && r.entries[1].recipeId === '',
  JSON.stringify(r));
r = call({ action: 'dinnerEntries', day: 'Thu', entries: JSON.stringify([
  { name: '  ', recipeId: 'id-orphan' },
  { menu: 'Stew', recipe_id: 'id-13' },
]) });
check('dinnerEntries drops blank names, menu/recipe_id aliases',
  r.ok && r.entries.length === 1 && r.entries[0].name === 'Stew'
  && r.entries[0].recipeId === 'id-13', JSON.stringify(r.entries));
r = call({ action: 'dinnerEntries', day: 'Wed', entries: '[]' });
check('empty entries clears B and C', r.ok && r.menu === ''
  && r.recipeId === '' && r.entries.length === 0
  && dinnerCells(4)[1] === '' && dinnerCells(4)[2] === '',
  JSON.stringify(dinnerCells(4)));
r = call({ action: 'dinnerEntries', day: 'Wed', entries: '[not json' });
check('invalid entries JSON refused', !r.ok && /not valid JSON/.test(r.error),
  r.error || '');
r = call({ action: 'dinnerEntries', day: 'Wed' });
check('missing entries refused', !r.ok && /Missing entries/.test(r.error),
  r.error || '');
r = call({ action: 'dinnerEntries', day: 'Wed', entries: '{"name":"x"}' });
check('non-array entries refused', !r.ok && /must be a JSON array/.test(r.error),
  r.error || '');
r = call({ action: 'dinnerEntries', day: 'Funday', entries: '[]' });
check('bad day refused', !r.ok && /Bad day/.test(r.error), r.error || '');

// Legacy single write against multi/single days (backward compat).
call({ action: 'dinnerEntries', day: 'Fri', entries: JSON.stringify([
  { name: 'Pizza', recipeId: 'id-20' }, { name: 'Wings', recipeId: 'id-21' },
]) });
r = call({ action: 'dinner', day: 'Fri', menu: 'Soup' }); // absent recipeId
check('old write on multi day: single entry, no link smearing',
  r.ok && r.entries.length === 1 && r.recipeId === ''
  && dinnerCells(6)[1] === 'Soup'
  && JSON.parse(dinnerCells(6)[2]).length === 1, JSON.stringify(r));
call({ action: 'dinnerSet', day: 'Sat', menu: 'Chili', recipeId: 'id-7' });
r = call({ action: 'dinner', day: 'Sat', menu: 'Chili (spicy)' });
check('old write absent id preserves SINGLE link, C stays JSON',
  r.ok && r.recipeId === 'id-7' && r.entries.length === 1
  && JSON.parse(dinnerCells(7)[2])[0].recipeId === 'id-7',
  JSON.stringify(r));
r = call({ action: 'dinnerSet', day: 'Sat', menu: '', recipeId: 'id-7' });
check('legacy blank menu clears both cells', r.ok && r.entries.length === 0
  && dinnerCells(7)[1] === '' && dinnerCells(7)[2] === '',
  JSON.stringify(dinnerCells(7)));

// Legacy plain-recipeId C cell (pre-v2.6 sheet, never rewritten).
dinnerSheet.getRange(8, 1, 1, 3).setValues([['Sun', 'Mac + cheese', 'legacy-1']]);
r = call({ action: 'get' });
check('legacy C id: whole B is one linked entry (never split)',
  r.dinner[6].entries.length === 1
  && r.dinner[6].entries[0].name === 'Mac + cheese'
  && r.dinner[6].recipeId === 'legacy-1', JSON.stringify(r.dinner[6]));
r = call({ action: 'dinner', day: 'Sun', menu: 'Mac + cheese bowl' });
check('old write preserves legacy-cell link', r.ok
  && r.recipeId === 'legacy-1' && r.entries.length === 1, JSON.stringify(r));

// Kelly hand-editing B in the Sheet: B wins, ids preserved by name.
call({ action: 'dinnerEntries', day: 'Wed', entries: JSON.stringify([
  { name: 'Tacos', recipeId: 'id-9' }, { name: 'Spanish rice' },
]) });
dinnerSheet.getRange(4, 2).setValue('Spanish rice + Tacos + Guac');
r = call({ action: 'get' });
check('hand-edit B reorder+add: links follow names, new entry manual',
  r.dinner[2].entries.length === 3
  && r.dinner[2].entries[0].recipeId === ''
  && r.dinner[2].entries[1].recipeId === 'id-9'
  && r.dinner[2].entries[2].name === 'Guac'
  && r.dinner[2].recipeId === 'id-9', JSON.stringify(r.dinner[2].entries));
dinnerSheet.getRange(4, 2).setValue('Burritos + Spanish rice');
r = call({ action: 'get' });
check('hand-edit B rename unlinks renamed dish',
  r.dinner[2].entries[0].name === 'Burritos'
  && r.dinner[2].entries[0].recipeId === ''
  && r.dinner[2].recipeId === '', JSON.stringify(r.dinner[2].entries));
dinnerSheet.getRange(4, 2).setValue('');
r = call({ action: 'get' });
check('hand-edit B cleared clears day despite stale C',
  r.dinner[2].entries.length === 0 && r.dinner[2].menu === ''
  && r.dinner[2].recipeId === '', JSON.stringify(r.dinner[2]));
call({ action: 'dinnerEntries', day: 'Wed', entries: JSON.stringify([
  { name: 'Tacos', recipeId: 'id-1' }, { name: 'Tacos', recipeId: 'id-2' },
]) });
dinnerSheet.getRange(4, 2).setValue('tacos + Tacos + Tacos');
r = call({ action: 'get' });
check('hand-edit duplicate names consume each id once',
  r.dinner[2].entries.map(e => e.recipeId).join(',')
    === 'id-1,id-2,', JSON.stringify(r.dinner[2].entries));
dinnerSheet.getRange(2, 1, 1, 3).setValues([['Mon', 'Soup + Salad', '']]);
r = call({ action: 'get' });
check('hand-typed B with no C splits into manual entries',
  r.dinner[0].entries.length === 2 && r.dinner[0].recipeId === ''
  && r.dinner[0].menu === 'Soup + Salad', JSON.stringify(r.dinner[0]));
dinnerSheet.getRange(2, 3).setValue('[not json');
r = call({ action: 'get' });
check('garbled C JSON falls back to manual B split',
  r.dinner[0].entries.length === 2 && r.dinner[0].recipeId === '',
  JSON.stringify(r.dinner[0]));

// ---- recipes: first claim, edit-by-anyone, owner preserved ----
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Matthew',
  updatedAt: '1000', json: card('id-1', 'Matthew', 1000) }, true);
check('first claim applies', r.ok && r.applied && r.claimed
  && r.recipe.owner === 'Matthew', JSON.stringify(r.recipe && r.recipe.owner));
check('Recipes tab auto-created with headers',
  ss.sheets.Recipes.getRange(1, 1, 1, 5).getValues()[0].join(',')
    === 'id,owner,updatedAt,deleted,json', '');
r = call({ action: 'recipeUpsert', id: 'id-2', owner: '',
  updatedAt: '1000', json: card('id-2', '', 1000) }, true);
check('ownerless first claim refused', !r.ok && /Set your name/.test(r.error),
  r.error || '');
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Kelly',
  updatedAt: '2000',
  json: card('id-1', 'Kelly', 2000, { favorite: true, notes: 'extra lime' }) }, true);
check('non-owner edit applies, owner preserved', r.ok && r.applied
  && r.recipe.owner === 'Matthew'
  && JSON.parse(r.recipe.json).owner === 'Matthew'
  && JSON.parse(r.recipe.json).favorite === true, JSON.stringify(r.recipe.owner));

// ---- LWW stale + equal-timestamp first-writer ----
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Matthew',
  updatedAt: '1500', json: card('id-1', 'Matthew', 1500, { notes: 'old' }) }, true);
check('stale upsert rejected with stored row', r.ok && !r.applied
  && r.reason === 'stale' && r.recipe.updatedAt === 2000, JSON.stringify(r.reason));
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Kelly',
  updatedAt: '2000', json: card('id-1', 'Kelly', 2000, { notes: 'tie' }) }, true);
check('equal updatedAt keeps first writer', r.ok && !r.applied
  && r.reason === 'stale'
  && JSON.parse(r.recipe.json).notes === 'extra lime', '');

// ---- delete: owner-only, tombstone, resurrect owner-only ----
r = call({ action: 'recipeDelete', id: 'id-1', owner: 'Kelly',
  updatedAt: '3000' }, true);
check('non-owner delete refused, dynamic owner in error', r.ok && !r.applied
  && r.reason === 'owner_mismatch' && /Only Matthew can delete/.test(r.error)
  && r.recipe.deleted === false, r.error || '');
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Kelly',
  updatedAt: '3000',
  json: card('id-1', 'Kelly', 3000, { deleted: true }) }, true);
check('non-owner delete-via-upsert refused', r.ok && !r.applied
  && r.reason === 'owner_mismatch', JSON.stringify(r.reason));
r = call({ action: 'recipeDelete', id: 'id-1', owner: 'matthew',
  updatedAt: '3000' }, true);
check('owner delete tombstones (name case-insensitive)', r.ok && r.applied
  && r.recipe.deleted === true
  && JSON.parse(r.recipe.json).title === 'Tacos id-1', '');
r = call({ action: 'recipesList' });
check('list includes tombstone with title',
  r.ok && r.recipes.length === 1 && r.recipes[0].deleted === true
  && r.recipes[0].title === 'Tacos id-1', JSON.stringify(r.recipes[0].title));
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Kelly',
  updatedAt: '4000', json: card('id-1', 'Kelly', 4000) }, true);
check('non-owner resurrect refused', r.ok && !r.applied
  && r.reason === 'owner_mismatch', JSON.stringify(r.reason));
r = call({ action: 'recipeUpsert', id: 'id-1', owner: 'Matthew',
  updatedAt: '4000', json: card('id-1', 'Matthew', 4000) }, true);
check('owner resurrect applies', r.ok && r.applied && !r.recipe.deleted, '');
r = call({ action: 'recipeDelete', id: 'ghost-1', owner: 'Kelly',
  title: 'Ghost soup', updatedAt: '5000' }, true);
check('delete unknown id creates tombstone', r.ok && r.applied
  && r.recipe.deleted === true && r.recipe.owner === 'Kelly', '');
r = call({ action: 'recipesList', since: '4500' });
check('recipesList since filter', r.ok && r.recipes.length === 1
  && r.recipes[0].id === 'ghost-1', JSON.stringify(r.count));

// ---- 45k guard: strip prose, keep valid JSON + ingredients ----
const big = card('big-1', 'Kelly', 1000, {
  description: 'x'.repeat(60000), summary: 'y'.repeat(5000),
  ingredients: ['1 cup flour', '2 eggs'],
  instructions: ['Mix.', 'Bake.'], dirty: true,
});
r = call({ action: 'recipeUpsert', id: 'big-1', owner: 'Kelly',
  updatedAt: '1000', json: big }, true);
const stored = r.recipe && JSON.parse(r.recipe.json);
check('>45k json stripped to fit cell', r.ok && r.applied && r.truncated
  && r.recipe.json.length <= 45000, 'len=' + (r.recipe || {}).json.length);
check('stripped card valid, ingredients kept, dirty removed',
  !!stored && stored._truncated === true
  && stored.ingredients.length === 2 && !('dirty' in stored)
  && !('description' in stored), '');
const huge = card('big-2', 'Kelly', 1000, {
  ingredients: Array.from({ length: 400 }, (_, i) => 'ingredient ' + i + ' ' + 'z'.repeat(300)),
  instructions: Array.from({ length: 400 }, (_, i) => 'step ' + i + ' ' + 'z'.repeat(300)),
});
r = call({ action: 'recipeUpsert', id: 'big-2', owner: 'Kelly',
  updatedAt: '1000', json: huge }, true);
check('huge lists capped/dropped to fit', r.ok && r.truncated
  && r.recipe.json.length <= 45000
  && JSON.parse(r.recipe.json).ingredients.length > 0,
  'len=' + (r.recipe || {}).json.length);

// ---- dinner notes column D + clear week (v2.6.1) ----
function dinnerCells4(row) {
  return dinnerSheet.getRange(row, 1, 1, 4).getValues()[0];
}
check('Dinner header D = Notes',
  dinnerSheet.getRange(1, 4).getValue() === 'Notes', '');
call({ action: 'dinnerEntries', day: 'Wed', entries: JSON.stringify([
  { name: 'Tacos', recipeId: 'id-9' }, { name: 'Rice' }]) });
r = call({ action: 'get' });
check('get rows carry notes "" by default',
  r.dinner.every(d => typeof d.notes === 'string')
  && r.dinner[2].notes === '', JSON.stringify(r.dinner[2]));
r = call({ action: 'dinnerNotes', day: 'Wed',
  notes: 'Start rice at 5:30.\nChicken is marinating.' });
check('dinnerNotes GET write returns ok/day/notes',
  r.ok && r.day === 'Wed'
  && r.notes === 'Start rice at 5:30.\nChicken is marinating.',
  JSON.stringify(r));
check('dinnerNotes writes D only, B/C untouched',
  dinnerCells4(4)[1] === 'Tacos + Rice'
  && JSON.parse(dinnerCells4(4)[2]).length === 2
  && dinnerCells4(4)[3] === 'Start rice at 5:30.\nChicken is marinating.',
  JSON.stringify(dinnerCells4(4)));
r = call({ action: 'get' });
check('get returns notes with entries',
  r.dinner[2].notes === 'Start rice at 5:30.\nChicken is marinating.'
  && r.dinner[2].entries.length === 2, JSON.stringify(r.dinner[2]));
r = call({ action: 'dinnerEntries', day: 'Wed', entries: JSON.stringify([
  { name: 'Burritos' }]) });
check('dinnerEntries preserves D (and reports it)',
  r.ok && r.notes === 'Start rice at 5:30.\nChicken is marinating.'
  && dinnerCells4(4)[3] === 'Start rice at 5:30.\nChicken is marinating.'
  && dinnerCells4(4)[1] === 'Burritos', JSON.stringify(r));
r = call({ action: 'dinner', day: 'Wed', menu: 'Soup', recipeId: '' });
check('legacy dinner write preserves D',
  r.ok && dinnerCells4(4)[3].indexOf('Start rice') === 0
  && dinnerCells4(4)[1] === 'Soup', JSON.stringify(dinnerCells4(4)));
r = call({ action: 'dinnerSet', day: 'Wed', menu: '', recipeId: '' });
check('legacy blank-menu clear preserves D',
  r.ok && dinnerCells4(4)[1] === '' && dinnerCells4(4)[2] === ''
  && dinnerCells4(4)[3].indexOf('Start rice') === 0,
  JSON.stringify(dinnerCells4(4)));
call({ action: 'dinnerEntries', day: 'Wed',
  entries: JSON.stringify([{ name: 'Tacos' }]) });
r = call({ action: 'dinnerNotes', day: 'Wed', notes: '' });
check('empty notes clears D only',
  r.ok && r.notes === '' && dinnerCells4(4)[3] === ''
  && dinnerCells4(4)[1] === 'Tacos'
  && JSON.parse(dinnerCells4(4)[2]).length === 1,
  JSON.stringify(dinnerCells4(4)));
r = call({ action: 'dinnerNotes', day: 'Thu', notes: 'POST note' }, true);
check('dinnerNotes POST form', r.ok && r.notes === 'POST note'
  && dinnerCells4(5)[3] === 'POST note', JSON.stringify(r));
r = JSON.parse(sandbox.doPost({
  parameter: {},
  postData: { type: 'application/json', contents: JSON.stringify({
    token: 'test-token', action: 'dinnerNotes', day: 'Fri',
    notes: 'JSON body note' }) },
}).text);
check('dinnerNotes JSON body', r.ok && r.day === 'Fri'
  && dinnerCells4(6)[3] === 'JSON body note', JSON.stringify(r));
r = call({ action: 'dinnerNotes', day: 'Fri', notes: '   ' });
check('blank notes clears D', r.ok && r.notes === ''
  && dinnerCells4(6)[3] === '', JSON.stringify(r));
r = call({ action: 'dinnerNotes', day: 'Fri' });
check('missing notes refused', !r.ok && /Missing notes/.test(r.error),
  r.error || '');
r = call({ action: 'dinnerNotes', day: 'Funday', notes: 'x' });
check('dinnerNotes bad day refused', !r.ok && /Bad day/.test(r.error),
  r.error || '');
dinnerSheet.getRange(3, 4).setValue('Kelly hand-typed note');
r = call({ action: 'get' });
check('hand-typed D note reads back',
  r.dinner[1].notes === 'Kelly hand-typed note',
  JSON.stringify(r.dinner[1]));
// Clear week: B+C+D all 7 rows, A labels + shopping untouched.
call({ action: 'dinnerNotes', day: 'Mon', notes: 'Mon note' });
const shopBefore = call({ action: 'get' }).shopping.length;
r = call({ action: 'dinnerClearWeek' });
check('dinnerClearWeek ok', r.ok === true, JSON.stringify(r));
let weekBlank = true, labelsKept = true;
for (let row = 2; row <= 8; row++) {
  const c = dinnerCells4(row);
  if (c[1] !== '' || c[2] !== '' || c[3] !== '') weekBlank = false;
  if (c[0] !== ['Mon','Tue','Wed','Thu','Fri','Sat','Sun'][row - 2])
    labelsKept = false;
}
check('clear week empties B+C+D, keeps day labels',
  weekBlank && labelsKept, '');
r = call({ action: 'get' });
check('get after clear week: 7 blank days, shopping untouched',
  r.dinner.length === 7
  && r.dinner.every(d => d.menu === '' && d.entries.length === 0
      && d.notes === '' && d.recipeId === '')
  && r.shopping.length === shopBefore, JSON.stringify(r.dinner[0]));
r = call({ action: 'dinnerClearWeek' }, true);
check('dinnerClearWeek POST too', r.ok === true, JSON.stringify(r));

// ---- token / unknown action unchanged ----
r = JSON.parse(sandbox.doGet({ parameter: { token: 'wrong', action: 'get' } }).text);
check('bad token refused', !r.ok && /Bad token/.test(r.error), r.error || '');
r = call({ action: 'nope' });
check('unknown action refused', !r.ok && /Unknown action/.test(r.error), r.error || '');

console.log(pass + ' passed, ' + fail + ' failed');
if (fail > 0) process.exit(1);
