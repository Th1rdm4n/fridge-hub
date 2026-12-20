package com.muse.fridgehub;

import java.util.Calendar;

/** Pure date math for the full-month calendar grid (desktop-testable). */
public final class MonthGrid {
    /** Weekday (Calendar.SUNDAY..SATURDAY) of the 1st of year/month (month 0-11). */
    public static int firstWeekday(int year, int month) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, 1);
        return c.get(Calendar.DAY_OF_WEEK);
    }

    public static int daysInMonth(int year, int month) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, 1);
        return c.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    /** Rows needed for a Sunday-first grid (4-6). Always render 6 for stability. */
    public static int rowsNeeded(int year, int month) {
        int offset = firstWeekday(year, month) - Calendar.SUNDAY;
        return (offset + daysInMonth(year, month) + 6) / 7;
    }

    /** Start-of-day millis for a cell: row 0-5, col 0-6 (Sun-Sat). May fall
     *  in the previous/next month. */
    public static long cellDayMs(int year, int month, int row, int col) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, 1);
        int offset = c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY;
        c.add(Calendar.DAY_OF_YEAR, row * 7 + col - offset);
        return c.getTimeInMillis();
    }

    public static boolean inMonth(long dayMs, int year, int month) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayMs);
        return c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month;
    }

    /** {year, month} shifted by delta months. */
    public static int[] shiftMonth(int year, int month, int delta) {
        int total = year * 12 + month + delta;
        int y = total / 12;
        int m = total % 12;
        if (m < 0) { m += 12; y--; }
        return new int[]{y, m};
    }

    private MonthGrid() {}
}
