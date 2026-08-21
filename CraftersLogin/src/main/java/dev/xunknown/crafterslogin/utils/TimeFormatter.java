package dev.xunknown.crafterslogin.utils;

public class TimeFormatter {

    public static String formatDuration(long milliseconds) {
        if (milliseconds <= 0) return "0s";

        long seconds = milliseconds / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;

        StringBuilder result = new StringBuilder();

        if (days > 0) {
            result.append(days).append("d ");
            hours %= 24;
        }
        if (hours > 0) {
            result.append(hours).append("h ");
            minutes %= 60;
        }
        if (minutes > 0) {
            result.append(minutes).append("m ");
            seconds %= 60;
        }
        if (seconds > 0 && days == 0 && hours == 0) {
            result.append(seconds).append("s");
        }

        return result.toString().trim();
    }

    public static String formatTimestamp(long timestamp) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return sdf.format(new java.util.Date(timestamp));
    }
}
