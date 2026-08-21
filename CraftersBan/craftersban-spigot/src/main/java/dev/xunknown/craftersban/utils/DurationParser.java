package dev.xunknown.craftersban.utils;

import java.util.regex.Pattern;
import java.util.regex.Matcher;

public class DurationParser {
    
    private static final Pattern TIME_PATTERN = Pattern.compile("(\\d+)([smhdwy])");
    
    public static long parseDuration(String duration) {
        if (duration == null || duration.equalsIgnoreCase("perm") || duration.equalsIgnoreCase("permanent")) {
            return -1L;
        }

        long totalMillis = 0;
        boolean found = false;
        Matcher matcher = TIME_PATTERN.matcher(duration.toLowerCase());

        while (matcher.find()) {
            found = true;
            long amount = Long.parseLong(matcher.group(1));
            String unit = matcher.group(2);

            switch (unit) {
                case "s": totalMillis += amount * 1000L; break;
                case "m": totalMillis += amount * 60L * 1000L; break;
                case "h": totalMillis += amount * 60L * 60L * 1000L; break;
                case "d": totalMillis += amount * 24L * 60L * 60L * 1000L; break;
                case "w": totalMillis += amount * 7L * 24L * 60L * 60L * 1000L; break;
                case "y": totalMillis += amount * 365L * 24L * 60L * 60L * 1000L; break;
            }
        }

        // -2L = sentinel meaning "this string is not a duration" (caller should treat arg as reason)
        return found ? totalMillis : -2L;
    }
    
    public static long parse(String duration) {
        // Alias para compatibilidad
        return parseDuration(duration);
    }
    
    public static String formatDuration(long millis) {
        if (millis == -1L) {
            return "Permanent";
        }
        
        long seconds = millis / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;
        long weeks = days / 7;
        long months = days / 30;
        long years = days / 365;
        
        StringBuilder result = new StringBuilder();
        
        if (years > 0) {
            result.append(years).append("y ");
            days %= 365;
        }
        
        months = days / 30;
        if (months > 0) {
            result.append(months).append("mo ");
            days %= 30;
        }
        
        weeks = days / 7;
        if (weeks > 0) {
            result.append(weeks).append("w ");
            days %= 7;
        }
        
        if (days > 0) {
            result.append(days).append("d ");
        }
        
        hours %= 24;
        if (hours > 0) {
            result.append(hours).append("h ");
        }
        
        minutes %= 60;
        if (minutes > 0) {
            result.append(minutes).append("m ");
        }
        
        seconds %= 60;
        if (seconds > 0) {
            result.append(seconds).append("s");
        }
        
        return result.toString().trim();
    }
}
