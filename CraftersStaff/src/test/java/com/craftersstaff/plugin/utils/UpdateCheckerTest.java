package com.craftersstaff.plugin.utils;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("CraftersStaff update checker")
final class UpdateCheckerTest {

    @Test
    void ignoresLegacyV12ReleaseWhenRunning3x() {
        String modrinthJson = "["
                + "{\"version_number\":\"v12.0.0\",\"date_published\":\"2026-04-01T12:00:00Z\"}"
                + "]";
        JsonArray versions = new Gson().fromJson(modrinthJson, JsonArray.class);

        assertNull(UpdateChecker.selectLatestVersion(versions, "3.0"));
        assertFalse(UpdateChecker.isNewerVersion("v12.0.0", "3.0"));
    }

    @Test
    void selectsNewestReleaseByPublishDateAndDetectsRealUpdates() {
        String modrinthJson = "["
                + "{\"version_number\":\"v12.0.0\",\"date_published\":\"2026-04-01T12:00:00Z\"},"
                + "{\"version_number\":\"3.0\",\"date_published\":\"2026-12-01T12:00:00Z\"},"
                + "{\"version_number\":\"3.1.0\",\"date_published\":\"2026-12-03T12:00:00Z\"}"
                + "]";
        JsonArray versions = new Gson().fromJson(modrinthJson, JsonArray.class);

        String latest = UpdateChecker.selectLatestVersion(versions, "3.0");
        assertEquals("3.1.0", latest);
        assertTrue(UpdateChecker.isNewerVersion(latest, "3.0"));
        assertFalse(UpdateChecker.isNewerVersion("3.0", "3.0"));
    }
}
