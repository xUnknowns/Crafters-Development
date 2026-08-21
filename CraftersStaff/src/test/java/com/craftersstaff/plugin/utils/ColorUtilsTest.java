package com.craftersstaff.plugin.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorUtilsTest {

    @Test
    void translateShouldHandleLegacyColors() {
        String input = "&aHello";
        String translated = ColorUtils.translate(input);
        assertNotEquals(input, translated);
        assertTrue(translated.contains("Hello"));
    }

    @Test
    void translateShouldHandleHexColors() {
        String input = "&#FF0000Hello";
        String translated = ColorUtils.translate(input);
        assertNotEquals(input, translated);
        assertTrue(translated.contains("Hello"));
    }

    @Test
    void stripColorShouldRemoveColors() {
        String input = "&aHello &bWorld";
        String translated = ColorUtils.translate(input);
        String stripped = ColorUtils.stripColor(translated);
        assertEquals("Hello World", stripped);
    }
}

