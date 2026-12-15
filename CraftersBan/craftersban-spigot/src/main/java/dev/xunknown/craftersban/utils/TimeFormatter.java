package dev.xunknown.craftersban.utils;

import org.bukkit.configuration.ConfigurationSection;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Formats dates and localized durations using settings from {@code punishments.yml}.
 */
public class TimeFormatter {

    private static String dateFormatPattern = "yyyy-MM-dd";
    private static String timeFormatPattern = "HH:mm:ss";

    private static volatile boolean compact = false;
    private static volatile String permanentLabel = "Permanent";
    private static volatile String expiredLabel = "Expired";
    private static volatile String zeroLabel = "0 seconds";

    private static volatile UnitLabel yearLabel   = new UnitLabel("year", "years", "y");
    private static volatile UnitLabel monthLabel  = new UnitLabel("month", "months", "mo");
    private static volatile UnitLabel weekLabel   = new UnitLabel("week", "weeks", "w");
    private static volatile UnitLabel dayLabel    = new UnitLabel("day", "days", "d");
    private static volatile UnitLabel hourLabel   = new UnitLabel("hour", "hours", "h");
    private static volatile UnitLabel minuteLabel = new UnitLabel("minute", "minutes", "m");
    private static volatile UnitLabel secondLabel = new UnitLabel("second", "seconds", "s");

    private record UnitLabel(String singular, String plural, String shortLabel) {
        String format(long value, boolean useCompact) {
            if (useCompact) {
                return value + shortLabel;
            }
            return value + " " + (value == 1L ? singular : plural);
        }
    }

    public static void setFormats(String datePattern, String timePattern) {
        if (datePattern != null && !datePattern.isEmpty()) {
            dateFormatPattern = datePattern;
        }
        if (timePattern != null && !timePattern.isEmpty()) {
            timeFormatPattern = timePattern;
        }
    }

    public static void configureDurationFormat(ConfigurationSection section) {
        if (section == null) {
            return;
        }
        compact = section.getBoolean("compact", false);
        permanentLabel = nonBlank(section.getString("permanent"), "Permanent");
        expiredLabel = nonBlank(section.getString("expired"), "Expired");
        zeroLabel = nonBlank(section.getString("zero"), compact ? "0s" : "0 seconds");

        ConfigurationSection units = section.getConfigurationSection("units");
        if (units != null) {
            yearLabel = readUnit(units, "year", "year", "years", "y");
            monthLabel = readUnit(units, "month", "month", "months", "mo");
            weekLabel = readUnit(units, "week", "week", "weeks", "w");
            dayLabel = readUnit(units, "day", "day", "days", "d");
            hourLabel = readUnit(units, "hour", "hour", "hours", "h");
            minuteLabel = readUnit(units, "minute", "minute", "minutes", "m");
            secondLabel = readUnit(units, "second", "second", "seconds", "s");
        }
    }

    private static UnitLabel readUnit(
            ConfigurationSection units, String key, String defSingular, String defPlural, String defShort) {
        ConfigurationSection u = units.getConfigurationSection(key);
        if (u == null) {
            return new UnitLabel(defSingular, defPlural, defShort);
        }
        return new UnitLabel(
            nonBlank(u.getString("singular"), defSingular),
            nonBlank(u.getString("plural"), defPlural),
            nonBlank(u.getString("short"), defShort)
        );
    }

    private static String nonBlank(String candidate, String fallback) {
        return (candidate == null || candidate.isBlank()) ? fallback : candidate;
    }

    public static String getPermanentLabel() {
        return permanentLabel;
    }

    public static String formatDuration(long millis) {
        if (millis < 0L) {
            return permanentLabel;
        }
        if (millis == 0L) {
            return zeroLabel;
        }
        long seconds = millis / 1_000L;
        if (seconds <= 0L) {
            return zeroLabel;
        }

        long minutes = seconds / 60L;
        long hours = minutes / 60L;
        long days = hours / 24L;

        long years = days / 365L;
        days %= 365L;
        long months = days / 30L;
        days %= 30L;
        long weeks = days / 7L;
        days %= 7L;

        long remHours = hours % 24L;
        long remMinutes = minutes % 60L;
        long remSeconds = seconds % 60L;

        List<String> parts = new ArrayList<>();
        if (years > 0) parts.add(yearLabel.format(years, compact));
        if (months > 0) parts.add(monthLabel.format(months, compact));
        if (weeks > 0) parts.add(weekLabel.format(weeks, compact));
        if (days > 0) parts.add(dayLabel.format(days, compact));
        if (remHours > 0) parts.add(hourLabel.format(remHours, compact));
        if (remMinutes > 0) parts.add(minuteLabel.format(remMinutes, compact));
        if (remSeconds > 0) parts.add(secondLabel.format(remSeconds, compact));

        return parts.isEmpty() ? zeroLabel : String.join(" ", parts);
    }

    public static String formatDate(long millis) {
        return new SimpleDateFormat(dateFormatPattern).format(new Date(millis));
    }

    public static String formatRemaining(long millis) {
        if (millis < 0L) {
            return permanentLabel;
        }
        long remaining = millis - System.currentTimeMillis();
        if (remaining <= 0L) {
            return expiredLabel;
        }
        return formatDuration(remaining);
    }

    public static String formatTime(long millis) {
        return new SimpleDateFormat(timeFormatPattern).format(new Date(millis));
    }
}
