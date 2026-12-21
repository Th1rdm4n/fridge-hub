package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dinner -> Recipe Box linking (v2.5.0) + multi-entry days (v2.6.0).
 * Pure logic, no Android/org.json deps, so it is desktop-testable
 * (same pattern as Ambient/DriveTime).
 *
 * A dinner day is a LIST of entries {name, recipeId?}: a linked Recipe
 * Box recipe, a manual side, leftovers — any mix, in order.
 *
 * Sheet protocol (shared Apps Script, Code.gs):
 *   Dinner tab: A=day (Mon..Sun), B=entry names joined " + "
 *               (human-readable; Kelly edits B directly in the Sheet),
 *               C=JSON array string of entries, authoritative when
 *               present/parseable (legacy sheets: C = plain recipeId
 *               for a single linked entry).
 *   action=get  -> dinner: [{day, menu (joined), recipeId (first linked
 *                  entry id or "", old-client compat), entries:[{name,
 *                  recipeId}], notes ("" when none)}, ...]
 *   action=dinnerEntries&day=Mon&entries=<JSON array string>
 *               writes B joined + C JSON; empty array clears both.
 *               Column D (notes) is preserved by entry writes.
 *   action=dinnerNotes&day=Mon&notes=<text> writes D only; empty
 *               clears D only. action=dinnerClearWeek clears B+C+D
 *               on all 7 rows. Days are persistent Mon-Sun slots:
 *               no week/date key, nothing auto-clears on Monday.
 *   action=dinner/dinnerSet (legacy single write) sets one entry.
 * Kelly hand-editing B: if B differs from the joined entry names, B
 * wins — split on " + ", preserving a recipeId only where a name still
 * matches a stored entry (exact, then case-insensitive, each id once).
 * The server applies that rule; reconcile() mirrors it client-side so
 * a payload whose menu/entries disagree still renders what B says.
 * Older scripts / manual edits simply have no entries, and every path
 * here tolerates that (legacy menu+recipeId fallback, exactly the
 * v2.5.0 behavior for a single linked dinner).
 */
public final class DinnerLink {
    public static final String[] DAYS =
            {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] DAYS_FULL =
            {"monday", "tuesday", "wednesday", "thursday", "friday",
             "saturday", "sunday"};

    /** One dish on a day: a name plus an optional Recipe Box link. */
    public static class Item {
        public String name = "";
        public String recipeId = "";
        public Item() {}
        public Item(String name, String recipeId) {
            this.name = cleanMenu(name);
            this.recipeId = this.name.length() == 0 ? "" : cleanId(recipeId);
        }
        public boolean hasRecipe() {
            return name.length() > 0 && recipeId.length() > 0;
        }
        public Item copy() { return new Item(name, recipeId); }
    }

    /**
     * One day. entries is the real model (v2.6.0); menu/recipeId are
     * the derived old-client view (joined names / first linked id),
     * kept in sync by setEntries() so v2.5.0 callers and tests hold.
     */
    public static class Entry {
        public String menu = "";
        public String recipeId = "";
        /** Cooking instructions for the day (Sheet column D, v2.6.1). */
        public String notes = "";
        /** True when the payload actually carried a notes field.
         *  A pre-v2.6.1 script omits it entirely; callers must NOT
         *  treat that absence as "note cleared" or a locally saved
         *  note would be wiped by the next pull. */
        public boolean hasNotesField = false;
        public List<Item> entries = new ArrayList<Item>();
        public boolean hasRecipe() {
            return menu.length() > 0 && recipeId.length() > 0;
        }
        public boolean hasNotes() { return notes.length() > 0; }
        public void setEntries(List<Item> items) {
            entries = cleanEntries(items);
            menu = joinedLabel(entries);
            recipeId = firstRecipeId(entries);
        }
    }

    /** Trimmed copy with blank names dropped (their links go too). */
    public static List<Item> cleanEntries(List<Item> items) {
        List<Item> out = new ArrayList<Item>();
        if (items == null) return out;
        for (Item it : items) {
            if (it == null) continue;
            Item c = new Item(it.name, it.recipeId);
            if (c.name.length() > 0) out.add(c);
        }
        return out;
    }

    public static List<Item> copyEntries(List<Item> items) {
        return cleanEntries(items);
    }

    /** Names joined " + " — the Sheet column B / old-client menu text. */
    public static String joinedLabel(List<Item> items) {
        StringBuilder b = new StringBuilder();
        for (Item it : cleanEntries(items)) {
            if (b.length() > 0) b.append(" + ");
            b.append(it.name);
        }
        return b.toString();
    }

    /** First linked entry's id, or "" (old-client recipeId view). */
    public static String firstRecipeId(List<Item> items) {
        if (items != null)
            for (Item it : items)
                if (it != null && it.hasRecipe()) return it.recipeId;
        return "";
    }

    public static boolean sameEntries(List<Item> a, List<Item> b) {
        List<Item> x = cleanEntries(a), y = cleanEntries(b);
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++)
            if (!x.get(i).name.equals(y.get(i).name)
                    || !x.get(i).recipeId.equals(y.get(i).recipeId))
                return false;
        return true;
    }

    // ---------- edit-dialog pure logic (add / delete / clear) ----------

    /** New list with a manual entry appended; blank text adds nothing.
     *  The input list is never mutated (dialog works on a copy). */
    public static List<Item> addManual(List<Item> items, String text) {
        List<Item> out = copyEntries(items);
        String name = cleanMenu(text);
        if (name.length() > 0) out.add(new Item(name, ""));
        return out;
    }

    /** New list without index idx; out-of-range is a no-op copy. */
    public static List<Item> removeAt(List<Item> items, int idx) {
        List<Item> out = copyEntries(items);
        if (idx >= 0 && idx < out.size()) out.remove(idx);
        return out;
    }

    /** Generic fresh-install demo day: one linked + one manual entry.
     *  Display-only example; never stored or synced. */
    public static List<Item> demoEntries() {
        List<Item> out = new ArrayList<Item>();
        out.add(new Item("Demo: Tacos", "demo"));
        out.add(new Item("Spanish rice", ""));
        return out;
    }

    /**
     * Hand-edited menu text vs stored entries (Kelly editing Sheet
     * column B): unchanged joined text keeps entries as-is; anything
     * else splits on " + ", preserving ids by name match (exact, then
     * case-insensitive; each id consumed once). Blank text = no entries.
     */
    public static List<Item> reconcile(String menuText, List<Item> stored) {
        String menu = cleanMenu(menuText);
        List<Item> clean = cleanEntries(stored);
        if (menu.equals(joinedLabel(clean))) return clean;
        List<Item> pool = copyEntries(clean);
        List<Item> out = new ArrayList<Item>();
        for (String part : menu.split(" \\+ ", -1)) {
            String name = part.trim();
            if (name.length() == 0) continue;
            out.add(new Item(name, takeId(pool, name)));
        }
        return out;
    }

    private static String takeId(List<Item> pool, String name) {
        for (int i = 0; i < pool.size(); i++)
            if (pool.get(i).name.equals(name))
                return pool.remove(i).recipeId;
        for (int i = 0; i < pool.size(); i++)
            if (pool.get(i).name.equalsIgnoreCase(name))
                return pool.remove(i).recipeId;
        return "";
    }

    /**
     * Legacy single-entry fallback: menu + recipeId. A linked menu is
     * ONE entry even if its name contains " + "; an unlinked menu with
     * " + " is a hand-typed multi-entry day and splits manual.
     */
    public static List<Item> legacyEntries(String menu, String recipeId) {
        String name = cleanMenu(menu);
        String id = cleanId(recipeId);
        List<Item> out = new ArrayList<Item>();
        if (name.length() == 0) return out;
        if (id.length() > 0) {
            out.add(new Item(name, id));
            return out;
        }
        return reconcile(name, out);
    }

    // ---------- entries JSON (Sheet column C / dinnerEntries param) ---

    /** [{"name":"Tacos","recipeId":"r-1"},{"name":"Rice","recipeId":""}] */
    public static String entriesJson(List<Item> items) {
        StringBuilder b = new StringBuilder("[");
        List<Item> clean = cleanEntries(items);
        for (int i = 0; i < clean.size(); i++) {
            if (i > 0) b.append(',');
            b.append("{\"name\":\"").append(jsonEscape(clean.get(i).name))
             .append("\",\"recipeId\":\"")
             .append(jsonEscape(clean.get(i).recipeId)).append("\"}");
        }
        return b.append(']').toString();
    }

    static String jsonEscape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (ch < 0x20) b.append(String.format(
                            Locale.US, "\\u%04x", (int) ch));
                    else b.append(ch);
            }
        }
        return b.toString();
    }

    /**
     * Parse an entries JSON array string. Returns null when the text is
     * not a JSON array at all (legacy plain id / garbled), so callers
     * can fall back; a parseable array yields cleaned items (possibly
     * empty). Item fields: name|menu|title, recipeId|recipe_id, numeric
     * ids tolerated, bare string items are manual entries.
     */
    public static List<Item> parseEntriesJson(String json) {
        if (json == null) return null;
        String s = json.trim();
        if (!s.startsWith("[") || !s.endsWith("]")) return null;
        List<Item> out = new ArrayList<Item>();
        for (String raw : topLevelElements(s)) {
            String item = raw.trim();
            if (item.startsWith("{")) {
                String name = topField(item, "name");
                if (name.length() == 0) name = topField(item, "menu");
                if (name.length() == 0) name = topField(item, "title");
                String id = topField(item, "recipeId");
                if (id.length() == 0) id = topField(item, "recipe_id");
                if (id.length() == 0) id = topField(item, "recipeID");
                Item it = new Item(name, id);
                if (it.name.length() > 0) out.add(it);
            } else if (item.startsWith("\"")) {
                Item it = new Item(readString(item, 0), "");
                if (it.name.length() > 0) out.add(it);
            }
            // numbers/objects-without-name/etc. are dropped, not fatal
        }
        return out;
    }

    /** Trim an id; JSON-ish junk ("null", "undefined", quotes) means none. */
    public static String cleanId(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\""))
            v = v.substring(1, v.length() - 1).trim();
        if (v.equalsIgnoreCase("null") || v.equalsIgnoreCase("undefined"))
            return "";
        return v;
    }

    /**
     * Normalize a day's cooking notes: outer whitespace trimmed,
     * internal line breaks kept (multi-line instructions), JSON-ish
     * junk ("null"/"undefined") and blank read as no note. Notes are
     * independent of entries: editing/clearing dishes never touches
     * them, and a note can exist on a day with no dishes yet.
     */
    public static String cleanNotes(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (v.equalsIgnoreCase("null") || v.equalsIgnoreCase("undefined"))
            return "";
        return v;
    }

    /** Cell label for a note: marker + text, or "" when no note. */
    public static String notesDisplayText(String notes) {
        String v = cleanNotes(notes);
        return v.length() == 0 ? "" : "\uD83D\uDCDD " + v;
    }

    /** Apps Script params for action=dinnerNotes (v2.6.1; empty
     *  notes clears column D only). */
    public static String[][] notesWriteParams(int dayIdx, String notes) {
        return new String[][]{
                {"day", DAYS[dayIdx]},
                {"notes", cleanNotes(notes)}};
    }

    private static String cleanMenu(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        return v.equalsIgnoreCase("null") ? "" : v;
    }

    /**
     * Recipe id to keep after a manual edit: preserved only when the menu
     * text is unchanged (ignoring surrounding whitespace); any real change
     * or a cleared menu drops the link.
     */
    public static String resolveRecipeId(String oldMenu, String oldRecipeId,
                                         String newMenu) {
        String next = cleanMenu(newMenu);
        if (next.length() == 0) return "";
        if (!next.equals(cleanMenu(oldMenu))) return "";
        return cleanId(oldRecipeId);
    }

    /** Cell label: linked dinners carry a book marker; plain ones don't. */
    public static String displayText(Entry e) {
        if (e == null || e.menu.length() == 0) return "";
        return e.hasRecipe() ? e.menu + "  \uD83D\uDCD6" : e.menu;
    }

    /** One stacked line in a day cell: book marker only when linked. */
    public static String displayText(Item it) {
        if (it == null || it.name.length() == 0) return "";
        return it.hasRecipe() ? it.name + "  \uD83D\uDCD6" : it.name;
    }

    /** Apps Script params for a legacy single-entry dinner write
     *  (recipeId always sent, empty = clear the link). */
    public static String[][] writeParams(int dayIdx, String menu,
                                         String recipeId) {
        return new String[][]{
                {"day", DAYS[dayIdx]},
                {"menu", cleanMenu(menu)},
                {"recipeId", cleanId(recipeId)}};
    }

    /** Apps Script params for action=dinnerEntries (v2.6.0). */
    public static String[][] entriesWriteParams(int dayIdx,
                                                List<Item> items) {
        return new String[][]{
                {"day", DAYS[dayIdx]},
                {"entries", entriesJson(items)}};
    }

    /**
     * Parse the dinner array from an action=get response. Current rows
     * {day, menu, recipeId, entries:[{name,recipeId}]}: entries are
     * authoritative, reconciled against menu when both are present and
     * disagree (hand-edited Sheet column B wins, ids by name match).
     * Legacy rows {day, menu, recipeId?} (recipe_id / numeric id /
     * name|title for menu tolerated) fall back to a single entry — or
     * manual entries split on " + " when unlinked. Positional rows
     * [day, menu, recipeId-or-entries-JSON] are accepted defensively.
     * Missing/garbled input yields 7 blank days rather than throwing,
     * so a script hiccup never blanks the tab logic.
     */
    public static Entry[] parse(String dinnerArrayJson) {
        Entry[] out = new Entry[7];
        for (int i = 0; i < 7; i++) out[i] = new Entry();
        if (dinnerArrayJson == null) return out;
        List<String> rows = topLevelElements(dinnerArrayJson.trim());
        for (int r = 0; r < rows.size(); r++) {
            String row = rows.get(r).trim();
            String day = "", menu = "", id = "", notes = "";
            boolean hasMenu = false, hasNotes = false;
            List<Item> entries = null;
            if (row.startsWith("{")) {
                day = topField(row, "day");
                hasMenu = hasField(row, "menu") || hasField(row, "name")
                        || hasField(row, "title");
                menu = topField(row, "menu");
                if (menu.length() == 0) menu = topField(row, "name");
                if (menu.length() == 0) menu = topField(row, "title");
                id = topField(row, "recipeId");
                if (id.length() == 0) id = topField(row, "recipe_id");
                if (id.length() == 0) id = topField(row, "recipeID");
                hasNotes = hasField(row, "notes") || hasField(row, "note");
                notes = topField(row, "notes");
                if (notes.length() == 0) notes = topField(row, "note");
                String rawEntries = fieldRaw(row, "entries");
                if (rawEntries != null) {
                    String raw = rawEntries.trim();
                    if (raw.startsWith("\"")) raw = readString(raw, 0);
                    entries = parseEntriesJson(raw);
                }
            } else if (row.startsWith("[")) {
                List<String> cells = topLevelElements(row);
                if (cells.size() > 0) day = scalar(cells.get(0));
                if (cells.size() > 1) { menu = scalar(cells.get(1)); hasMenu = true; }
                if (cells.size() > 2) {
                    String third = cells.get(2).trim();
                    entries = parseEntriesJson(
                            third.startsWith("\"") ? scalar(third) : third);
                    if (entries == null) id = scalar(third);
                }
                if (cells.size() > 3) {
                    notes = scalar(cells.get(3));
                    hasNotes = true;
                }
            } else {
                continue;
            }
            int idx = dayIndex(day);
            if (idx < 0 && day.trim().length() == 0 && r < 7) idx = r;
            if (idx < 0) continue;
            if (entries != null) {
                out[idx].setEntries(hasMenu
                        ? reconcile(menu, entries) : entries);
            } else {
                out[idx].setEntries(legacyEntries(menu, id));
            }
            out[idx].notes = cleanNotes(notes);
            out[idx].hasNotesField = hasNotes;
        }
        return out;
    }

    private static int dayIndex(String day) {
        String d = day == null ? "" : day.trim().toLowerCase(Locale.US);
        for (int i = 0; i < 7; i++)
            if (d.equals(DAYS[i].toLowerCase(Locale.US))
                    || d.equals(DAYS_FULL[i])) return i;
        return -1;
    }

    // ---------- tiny JSON scanner (strings/escapes/nesting aware) ----------

    /** Elements of a JSON array literal, as raw substrings. */
    static List<String> topLevelElements(String arrayJson) {
        List<String> out = new ArrayList<String>();
        String s = arrayJson == null ? "" : arrayJson.trim();
        if (!s.startsWith("[") || !s.endsWith("]")) return out;
        int depth = 0, start = -1;
        boolean inStr = false, esc = false;
        for (int i = 1; i < s.length() - 1; i++) {
            char ch = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') inStr = false;
                continue;
            }
            if (ch == '"') { inStr = true; if (start < 0) start = i; }
            else if (ch == '{' || ch == '[') { depth++; if (start < 0) start = i; }
            else if (ch == '}' || ch == ']') depth--;
            else if (ch == ',' && depth == 0) {
                if (start >= 0) out.add(s.substring(start, i));
                start = -1;
                continue;
            } else if (start < 0 && !Character.isWhitespace(ch)) start = i;
        }
        if (start >= 0) out.add(s.substring(start, s.length() - 1));
        return out;
    }

    /**
     * Top-level scalar field only: a "name"/"recipeId" nested inside
     * the entries array must never be mistaken for the row's own.
     * Missing/null/object/array values read as "".
     */
    static String topField(String objectJson, String key) {
        String raw = fieldRaw(objectJson, key);
        if (raw == null) return "";
        String v = raw.trim();
        if (v.startsWith("{") || v.startsWith("[")) return "";
        return scalar(v);
    }

    /** True when "key": appears as a key in this flat-ish object. */
    static boolean hasField(String objectJson, String key) {
        return fieldRaw(objectJson, key) != null;
    }

    /**
     * Raw JSON substring of "key"'s value (string/object/array/number),
     * or null when the key is absent. Nested values (the entries
     * array) come back whole for parseEntriesJson().
     * Only top-level keys count: a "entries" key nested inside another
     * value must not shadow the row's own.
     */
    static String fieldRaw(String objectJson, String key) {
        String needle = "\"" + key + "\"";
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int i = 0; i < objectJson.length(); i++) {
            char ch = objectJson.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') inStr = false;
                continue;
            }
            if (ch == '{' || ch == '[') { depth++; continue; }
            if (ch == '}' || ch == ']') { depth--; continue; }
            if (ch != '"') continue;
            // A string at depth 1 (directly in the row object): is it
            // our key followed by ':'?
            if (depth == 1 && objectJson.startsWith(needle, i)) {
                int j = i + needle.length();
                while (j < objectJson.length()
                        && Character.isWhitespace(objectJson.charAt(j))) j++;
                if (j < objectJson.length() && objectJson.charAt(j) == ':') {
                    j++;
                    while (j < objectJson.length()
                            && Character.isWhitespace(objectJson.charAt(j))) j++;
                    return rawValueAt(objectJson, j);
                }
            }
            inStr = true;
        }
        return null;
    }

    /** Raw JSON value substring starting at i (balanced, string-aware). */
    private static String rawValueAt(String s, int i) {
        if (i >= s.length()) return "";
        char first = s.charAt(i);
        if (first == '"') {
            boolean esc = false;
            for (int j = i + 1; j < s.length(); j++) {
                char ch = s.charAt(j);
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') return s.substring(i, j + 1);
            }
            return s.substring(i);
        }
        if (first == '{' || first == '[') {
            int depth = 0;
            boolean inStr = false, esc = false;
            for (int j = i; j < s.length(); j++) {
                char ch = s.charAt(j);
                if (inStr) {
                    if (esc) esc = false;
                    else if (ch == '\\') esc = true;
                    else if (ch == '"') inStr = false;
                    continue;
                }
                if (ch == '"') inStr = true;
                else if (ch == '{' || ch == '[') depth++;
                else if (ch == '}' || ch == ']') {
                    if (--depth == 0) return s.substring(i, j + 1);
                }
            }
            return s.substring(i);
        }
        int j = i;
        while (j < s.length() && ",}] \t\r\n".indexOf(s.charAt(j)) < 0) j++;
        return s.substring(i, j);
    }

    /** A positional cell: quoted string unescaped, bare token as-is. */
    private static String scalar(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.startsWith("\"")) return readString(v, 0);
        return v.equalsIgnoreCase("null") ? "" : v;
    }

    /** Read a JSON string starting at the opening quote, unescaping. */
    static String readString(String s, int quoteAt) {
        StringBuilder b = new StringBuilder();
        for (int i = quoteAt + 1; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') break;
            if (ch == '\\' && i + 1 < s.length()) {
                char e = s.charAt(++i);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        if (i + 4 < s.length()) {
                            try {
                                b.append((char) Integer.parseInt(
                                        s.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException ex) {
                                b.append('u');
                            }
                        } else b.append('u');
                        break;
                    default: b.append(e); break; // \" \\ \/ etc.
                }
            } else b.append(ch);
        }
        return b.toString();
    }

    private DinnerLink() {}
}
