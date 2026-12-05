package com.lzt841.gdxui.widget;

/** Small immutable Gregorian date/time value that is safe to use on desktop, Android, iOS and GWT. */
public final class UiDateTime implements Comparable<UiDateTime> {
    private static final int[] MONTH_WEEKDAY_OFFSETS = {0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4};
    public final int year, month, day, hour, minute, second;

    public UiDateTime(int year, int month, int day, int hour, int minute) {
        this(year, month, day, hour, minute, 0);
    }

    /** Creates a date/time value with second precision. */
    public UiDateTime(int year, int month, int day, int hour, int minute, int second) {
        if (year < 1 || year > 9999 || month < 1 || month > 12
            || day < 1 || day > daysInMonth(year, month) || hour < 0 || hour > 23
            || minute < 0 || minute > 59 || second < 0 || second > 59)
            throw new IllegalArgumentException("Invalid date/time");
        this.year = year; this.month = month; this.day = day; this.hour = hour; this.minute = minute; this.second = second;
    }

    public static UiDateTime today() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        return new UiDateTime(now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH) + 1,
            now.get(java.util.Calendar.DAY_OF_MONTH), now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE), now.get(java.util.Calendar.SECOND));
    }

    public static boolean isLeapYear(int year) { return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0); }
    public static int daysInMonth(int year, int month) {
        switch (month) {
            case 2: return isLeapYear(year) ? 29 : 28;
            case 4: case 6: case 9: case 11: return 30;
            default: return 31;
        }
    }
    /** Monday=0 through Sunday=6. */
    public static int weekdayMonday0(int year, int month, int day) {
        int adjustedYear = year - (month < 3 ? 1 : 0);
        int sunday0 = (adjustedYear + adjustedYear / 4 - adjustedYear / 100 + adjustedYear / 400
            + MONTH_WEEKDAY_OFFSETS[month - 1] + day) % 7;
        return (sunday0 + 6) % 7;
    }
    /** Returns the day in the month represented by a Monday-first calendar cell (0-41), or 0 when blank. */
    public static int calendarDayAtCell(int year, int month, int cell) {
        if (year < 1 || year > 9999 || month < 1 || month > 12 || cell < 0 || cell >= 42)
            throw new IllegalArgumentException("Invalid calendar cell");
        int day = cell - weekdayMonday0(year, month, 1) + 1;
        return day >= 1 && day <= daysInMonth(year, month) ? day : 0;
    }

    /** Adds calendar days, preserving time and clamping to the supported years 1-9999. */
    public UiDateTime plusDays(int amount) {
        long target = Math.max(0, Math.min(maxEpochDay(), epochDay(year, month, day) + (long)amount));
        int low = 1, high = 9999;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (daysBeforeYear(mid) <= target) low = mid;
            else high = mid - 1;
        }
        int nextYear = low;
        int dayOfYear = (int)(target - daysBeforeYear(nextYear));
        int nextMonth = 1;
        while (dayOfYear >= daysInMonth(nextYear, nextMonth)) dayOfYear -= daysInMonth(nextYear, nextMonth++);
        return new UiDateTime(nextYear, nextMonth, dayOfYear + 1, hour, minute, second);
    }

    /** Adds minutes across day, month and year boundaries, clamping to years 1-9999. */
    public UiDateTime plusMinutes(int amount) {
        // Minute arithmetic changes the minute coordinate while retaining the
        // second field.  Clamping at the last supported minute therefore keeps
        // a minute-precision value at 23:59:00 instead of advancing it to
        // 23:59:59, while second-precision values still carry their seconds
        // across day boundaries.
        long currentMinute = epochDay(year, month, day) * 1440L + hour * 60L + minute;
        long targetMinute = Math.max(0, Math.min(maxEpochDay() * 1440L + 1439L,
            currentMinute + (long)amount));
        long targetDay = targetMinute / 1440L;
        int minuteOfDay = (int)(targetMinute % 1440L);
        UiDateTime date = plusDays((int)(targetDay - epochDay(year, month, day)));
        return new UiDateTime(date.year, date.month, date.day, minuteOfDay / 60, minuteOfDay % 60, second);
    }

    /** Adds months, clamping the day when the target month is shorter. */
    public UiDateTime plusMonths(int amount) {
        long index = (year - 1L) * 12 + month - 1 + (long)amount;
        index = Math.max(0, Math.min(9999L * 12 - 1, index));
        int nextYear = (int)(index / 12) + 1;
        int nextMonth = (int)(index % 12) + 1;
        return new UiDateTime(nextYear, nextMonth, Math.min(day, daysInMonth(nextYear, nextMonth)), hour, minute, second);
    }

    public boolean isBefore(UiDateTime other) { return compareTo(other) < 0; }
    public boolean isAfter(UiDateTime other) { return compareTo(other) > 0; }

    private static long maxEpochDay() { return epochDay(9999, 12, 31); }
    private static long epochDay(int year, int month, int day) {
        long result = daysBeforeYear(year);
        for (int current = 1; current < month; current++) result += daysInMonth(year, current);
        return result + day - 1;
    }
    private static long daysBeforeYear(int year) {
        long previous = year - 1L;
        return 365L * previous + previous / 4 - previous / 100 + previous / 400;
    }
    public UiDateTime withDate(int year, int month, int day) { return new UiDateTime(year, month, day, hour, minute, second); }
    public UiDateTime withTime(int hour, int minute) { return new UiDateTime(year, month, day, hour, minute, second); }
    public UiDateTime withTime(int hour, int minute, int second) { return new UiDateTime(year, month, day, hour, minute, second); }
    public UiDateTime withSecond(int second) { return new UiDateTime(year, month, day, hour, minute, second); }
    @Override public String toString() {
        return second == 0 ? String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d:%02d", year, month, day, hour, minute)
            : String.format(java.util.Locale.ROOT, "%04d-%02d-%02d %02d:%02d:%02d", year, month, day, hour, minute, second);
    }
    @Override public boolean equals(Object other) {
        if (!(other instanceof UiDateTime)) return false;
        UiDateTime value = (UiDateTime)other;
        return year == value.year && month == value.month && day == value.day && hour == value.hour && minute == value.minute && second == value.second;
    }
    @Override public int hashCode() { return ((((((year * 31 + month) * 31 + day) * 31 + hour) * 31 + minute) * 31 + second)); }
    @Override public int compareTo(UiDateTime other) {
        if (other == null) throw new NullPointerException("other");
        if (year != other.year) return year < other.year ? -1 : 1;
        if (month != other.month) return month < other.month ? -1 : 1;
        if (day != other.day) return day < other.day ? -1 : 1;
        if (hour != other.hour) return hour < other.hour ? -1 : 1;
        if (minute != other.minute) return minute < other.minute ? -1 : 1;
        return Integer.compare(second, other.second);
    }
}
