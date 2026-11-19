package com.craftersgate.plugin.actuator;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Resolves the message keys the core returns into text.
 *
 * <p>The core never sends user-facing sentences: it sends keys like
 * {@code gate.notice.movement_locked}. That keeps the Rust side free of colours, translations and
 * plugin branding.</p>
 *
 * <p><b>Zero-config.</b> CraftersGate writes no YAML into {@code plugins/CraftersGate/}: the
 * defaults live inside the JAR and are read from the classpath, so the data folder stays free of
 * files the operator would have to maintain. A satellite that wants rewordable text keeps its own
 * {@code messages.yml} and its own keys; this class only covers the effects Gate applies on its
 * own.</p>
 *
 * <p>A missing key renders as the key itself in yellow. That is deliberate: a silently empty
 * message looks like the effect did not run, and would be debugged as a bug in the bridge.</p>
 */
public final class GateMessages {

    /** Classpath location of the defaults, inside the JAR. Never copied to the data folder. */
    private static final String RESOURCE = "gate-messages.yml";
    private static final String DEFAULT_PREFIX = "&7[&bCraftersGate&7] &r";
    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.legacyAmpersand();

    private final YamlConfiguration file;
    private final String prefix;

    private GateMessages(YamlConfiguration file, String prefix) {
        this.file = file;
        this.prefix = prefix;
    }

    /**
     * Reads the packaged defaults from the classpath.
     *
     * <p>Never throws: a missing or broken resource degrades to "keys render as themselves",
     * which still tells the operator what happened.</p>
     */
    public static GateMessages load(ClassLoader loader, Logger logger) {
        YamlConfiguration yaml = new YamlConfiguration();
        String prefix = DEFAULT_PREFIX;

        try (InputStream stream = loader.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                logger.warning("[CraftersGate] " + RESOURCE + " is missing from the JAR; "
                        + "message keys will be shown raw.");
            } else {
                yaml.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
                String configured = yaml.getString("prefix");
                if (configured != null && !configured.isBlank()) {
                    prefix = configured;
                }
            }
        } catch (IOException | InvalidConfigurationException | RuntimeException failure) {
            logger.log(Level.WARNING, "[CraftersGate] Could not read " + RESOURCE
                    + "; message keys will be shown raw.", failure);
        }

        return new GateMessages(yaml, prefix);
    }

    /** Builds the component for {@code key}, prefixed and with {@code &} colour codes applied. */
    public Component render(String key) {
        return SERIALIZER.deserialize(prefix + raw(key));
    }

    /**
     * Same as {@link #render(String)}, with {@code %placeholder%} pairs filled first.
     *
     * <p>Pairs are passed as {@code "%key%", "value"} so a caller cannot silently swap two
     * arguments and print a version where the URL belongs.</p>
     */
    public Component render(String key, String... placeholders) {
        return SERIALIZER.deserialize(prefix + fill(raw(key), placeholders));
    }

    /**
     * Renders a key <em>without</em> the CraftersGate prefix.
     *
     * <p>Used by the lines that already carry their own tag: an update notice delivered on behalf
     * of a satellite must read as that satellite, not as CraftersGate speaking about it.</p>
     */
    public Component renderBare(String key, String... placeholders) {
        return SERIALIZER.deserialize(fill(raw(key), placeholders));
    }

    private static String fill(String text, String... placeholders) {
        for (int index = 0; index + 1 < placeholders.length; index += 2) {
            String value = placeholders[index + 1];
            text = text.replace(placeholders[index], value == null ? "" : value);
        }
        return text;
    }

    /** Raw text behind {@code key}, or the key itself when it is not configured. */
    public String raw(String key) {
        Objects.requireNonNull(key, "key");
        String message = file.getString(key);
        return message == null || message.isBlank() ? "&e" + key : message;
    }
}
