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
check('Dinner header C = RecipeId',
  ss.sheets.Dinner.getRange(1, 3).getValue() === 'RecipeId', '');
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

// ---- token / unknown action unchanged ----
r = JSON.parse(sandbox.doGet({ parameter: { token: 'wrong', action: 'get' } }).text);
check('bad token refused', !r.ok && /Bad token/.test(r.error), r.error || '');
r = call({ action: 'nope' });
check('unknown action refused', !r.ok && /Unknown action/.test(r.error), r.error || '');

console.log(pass + ' passed, ' + fail + ' failed');
if (fail > 0) process.exit(1);
