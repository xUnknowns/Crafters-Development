package dev.xunknown.craftersban.utils;

import java.text.SimpleDateFormat;
import java.util.Date;

/** Formats durations via Rust ({@link DurationParser#formatDuration}) and dates via Java locale. */
public class TimeFormatter {

    private static String dateFormatPattern = "yyyy-MM-dd";
    private static String timeFormatPattern = "HH:mm:ss";

    public static String formatDuration(long millis) {
        if (millis < 0) {
            return "Permanent";
        }
        return DurationParser.formatDuration(millis);
    }

    public static void setFormats(String datePattern, String timePattern) {
        if (datePattern != null && !datePattern.isEmpty()) {
            dateFormatPattern = datePattern;
        }
        if (timePattern != null && !timePattern.isEmpty()) {
            timeFormatPattern = timePattern;
        }
    }

    public static String formatDate(long millis) {
        return new SimpleDateFormat(dateFormatPattern).format(new Date(millis));
    }

    public static String formatRemaining(long millis) {
        if (millis < 0) {
            return "Permanent";
        }
        long remaining = millis - System.currentTimeMillis();
        if (remaining <= 0) {
            return "Expired";
        }
        return formatDuration(remaining);
    }

    public static String formatTime(long millis) {
        return new SimpleDateFormat(timeFormatPattern).format(new Date(millis));
    }
}
