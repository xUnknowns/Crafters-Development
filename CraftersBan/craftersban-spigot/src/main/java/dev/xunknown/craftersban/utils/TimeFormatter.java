package dev.xunknown.craftersban.utils;

import java.text.SimpleDateFormat;
import java.util.Date;

public class TimeFormatter {

    public static String formatDuration(long millis) {
        if (millis < 0) return "Permanent";
        long seconds = millis / 1000;
        long days = seconds / 86400;
        seconds %= 86400;
        long hours = seconds / 3600;
        seconds %= 3600;
        long minutes = seconds / 60;
        seconds %= 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (seconds > 0 || sb.length() == 0) sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private static String dateFormatPattern = "yyyy-MM-dd";
    private static String timeFormatPattern = "HH:mm:ss";

    public static void setFormats(String datePattern, String timePattern) {
        if (datePattern != null && !datePattern.isEmpty()) dateFormatPattern = datePattern;
        if (timePattern != null && !timePattern.isEmpty()) timeFormatPattern = timePattern;
    }

    public static String formatDate(long millis) {
        SimpleDateFormat sdf = new SimpleDateFormat(dateFormatPattern);
        return sdf.format(new Date(millis));
    }
    
    public static String formatRemaining(long millis) {
        if (millis < 0) return "Permanent";
        long remaining = millis - System.currentTimeMillis();
        if (remaining <= 0) return "Expired";
        return formatDuration(remaining);
    }

    public static String formatTime(long millis) {
        SimpleDateFormat sdf = new SimpleDateFormat(timeFormatPattern);
        return sdf.format(new Date(millis));
    }
}
