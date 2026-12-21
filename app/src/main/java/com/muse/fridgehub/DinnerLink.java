package com.muse.fridgehub;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dinner -> Recipe Box linking (v2.5.0). Pure logic, no Android/org.json
 * deps, so it is desktop-testable (same pattern as Ambient/DriveTime).
 *
 * Sheet protocol (shared Apps Script, Code.gs owned separately):
 *   Dinner tab: A=day (Mon..Sun), B=menu text, C=recipeId (new, optional)
 *   action=get  -> dinner: [{day, menu, recipeId?}, ...]
 *   action=dinner&day=Mon&menu=Tacos&recipeId=<id or empty>
 * Recipe Box writes a planned dinner with its recipe id (dinnerSet on its
 * side); older scripts / manual Sheet edits simply have no recipeId, and
 * every path here tolerates that (missing, null, numeric, or blank id all
 * mean "plain text dinner", exactly as before v2.5.0).
 *
 * Edit rule: saving a day with the SAME menu text preserves its recipeId;
 * changing the text (or clearing it) drops the link, so a manually typed
 * dinner never opens some other recipe.
 */
public final class DinnerLink {
    public static final String[] DAYS =
            {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] DAYS_FULL =
            {"monday", "tuesday", "wednesday", "thursday", "friday",
             "saturday", "sunday"};

    public static class Entry {
        public String menu = "";
        public String recipeId = "";
        public boolean hasRecipe() {
            return menu.length() > 0 && recipeId.length() > 0;
        }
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

    /** Apps Script params for a dinner write (recipeId always sent, empty
     *  = clear the link; old scripts ignore the extra param). */
    public static String[][] writeParams(int dayIdx, String menu,
                                         String recipeId) {
        return new String[][]{
                {"day", DAYS[dayIdx]},
                {"menu", cleanMenu(menu)},
                {"recipeId", cleanId(recipeId)}};
    }

    /**
     * Parse the dinner array from an action=get response. Accepts the
     * current object rows {day, menu, recipeId?} (recipe_id / numeric id /
     * name|title for menu tolerated) and, defensively, positional rows
     * [day, menu, recipeId?]. Missing/garbled input yields 7 blank entries
     * rather than throwing, so a script hiccup never blanks the tab logic.
     */
    public static Entry[] parse(String dinnerArrayJson) {
        Entry[] out = new Entry[7];
        for (int i = 0; i < 7; i++) out[i] = new Entry();
        if (dinnerArrayJson == null) return out;
        List<String> rows = topLevelElements(dinnerArrayJson.trim());
        for (int r = 0; r < rows.size(); r++) {
            String row = rows.get(r).trim();
            String day = "", menu = "", id = "";
            if (row.startsWith("{")) {
                day = field(row, "day");
                menu = field(row, "menu");
                if (menu.length() == 0) menu = field(row, "name");
                if (menu.length() == 0) menu = field(row, "title");
                id = field(row, "recipeId");
                if (id.length() == 0) id = field(row, "recipe_id");
                if (id.length() == 0) id = field(row, "recipeID");
            } else if (row.startsWith("[")) {
                List<String> cells = topLevelElements(row);
                if (cells.size() > 0) day = scalar(cells.get(0));
                if (cells.size() > 1) menu = scalar(cells.get(1));
                if (cells.size() > 2) id = scalar(cells.get(2));
            } else {
                continue;
            }
            int idx = dayIndex(day);
            if (idx < 0 && day.trim().length() == 0 && r < 7) idx = r;
            if (idx < 0) continue;
            out[idx].menu = cleanMenu(menu);
            // A link with no menu text is meaningless; drop it.
            out[idx].recipeId = out[idx].menu.length() == 0 ? "" : cleanId(id);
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

    /** Value of "key" in a flat JSON object: string, number, or "" if
     *  missing/null/object/array. Key match is exact and case-sensitive. */
    static String field(String objectJson, String key) {
        String needle = "\"" + key + "\"";
        int from = 0;
        while (true) {
            int at = objectJson.indexOf(needle, from);
            if (at < 0) return "";
            int i = at + needle.length();
            while (i < objectJson.length()
                    && Character.isWhitespace(objectJson.charAt(i))) i++;
            if (i >= objectJson.length() || objectJson.charAt(i) != ':') {
                from = at + needle.length(); // key text inside a value; keep looking
                continue;
            }
            i++;
            while (i < objectJson.length()
                    && Character.isWhitespace(objectJson.charAt(i))) i++;
            if (i >= objectJson.length()) return "";
            char ch = objectJson.charAt(i);
            if (ch == '"') return readString(objectJson, i);
            if (ch == '{' || ch == '[') return "";
            int j = i;
            while (j < objectJson.length()
                    && ",}] \t\r\n".indexOf(objectJson.charAt(j)) < 0) j++;
            String raw = objectJson.substring(i, j).trim();
            return raw.equalsIgnoreCase("null") ? "" : raw;
        }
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
