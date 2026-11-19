package com.craftersstaff.plugin.utils;

import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads a plugin's own identity without leaning on a deprecated accessor.
 *
 * <p>Paper replaced {@code Plugin#getDescription()} with {@code Plugin#getPluginMeta()}, but that
 * replacement only exists on recent servers: calling it from a 1.16 backend would fail while the
 * JVM links the class, before any {@code try} could help. The newer view is therefore looked up
 * once, by reflection, and skipped entirely when the server does not have it. Every name, version,
 * author and permission the plugin prints or compares comes from here, so the deprecated call lives
 * in a single method instead of being repeated across the codebase.</p>
 */
public final class PluginInfo {

    /**
     * The Paper 1.20.6+ view of {@code plugin.yml}, or {@code null} on a server without it.
     */
    private static final Meta META = Meta.load();

    private PluginInfo() {
    }

    /** Name declared in {@code plugin.yml}. */
    public static String name(Plugin plugin) {
        Object value = META == null ? null : META.read(plugin, META.name);
        return value instanceof String text && !text.isEmpty() ? text : description(plugin).getName();
    }

    /** Version declared in {@code plugin.yml}, exactly as the build wrote it. */
    public static String version(Plugin plugin) {
        Object value = META == null ? null : META.read(plugin, META.version);
        return value instanceof String text && !text.isEmpty() ? text : description(plugin).getVersion();
    }

    /** Declared authors, empty when the plugin lists none. */
    public static List<String> authors(Plugin plugin) {
        Object value = META == null ? null : META.read(plugin, META.authors);
        if (value instanceof List<?> listed) {
            List<String> authors = new ArrayList<>(listed.size());
            for (Object entry : listed) {
                if (entry != null) {
                    authors.add(String.valueOf(entry));
                }
            }
            return authors;
        }
        return description(plugin).getAuthors();
    }

    /** Permissions declared in {@code plugin.yml}, empty when the plugin declares none. */
    public static List<Permission> permissions(Plugin plugin) {
        Object value = META == null ? null : META.read(plugin, META.permissions);
        if (value instanceof List<?> listed) {
            List<Permission> permissions = new ArrayList<>(listed.size());
            for (Object entry : listed) {
                if (entry instanceof Permission permission) {
                    permissions.add(permission);
                }
            }
            return permissions;
        }
        return description(plugin).getPermissions();
    }

    /**
     * The pre-1.20.6 accessor, the only one that exists from 1.16 to 1.20.5.
     */
    @SuppressWarnings("deprecation")
    private static PluginDescriptionFile description(Plugin plugin) {
        return plugin.getDescription();
    }

    /**
     * The {@code PluginMeta} lookups, resolved once and used only when the server has them.
     *
     * <p>Reflection instead of a direct call is deliberate: a field or parameter typed
     * {@code PluginMeta} would make the JVM resolve that missing class while linking this file on
     * an older server, which no {@code catch} can recover from.</p>
     */
    private static final class Meta {

        private final Method accessor;
        private final Method name;
        private final Method version;
        private final Method authors;
        private final Method permissions;

        private Meta(Method accessor, Method name, Method version, Method authors, Method permissions) {
            this.accessor = accessor;
            this.name = name;
            this.version = version;
            this.authors = authors;
            this.permissions = permissions;
        }

        /** {@code null} when the server predates {@code PluginMeta}. */
        private static Meta load() {
            try {
                ClassLoader loader = Plugin.class.getClassLoader();
                Class<?> metaType = Class.forName(
                        "io.papermc.paper.plugin.configuration.PluginMeta", false, loader);
                return new Meta(
                        Plugin.class.getMethod("getPluginMeta"),
                        metaType.getMethod("getName"),
                        metaType.getMethod("getVersion"),
                        metaType.getMethod("getAuthors"),
                        metaType.getMethod("getPermissions"));
            } catch (ClassNotFoundException | NoSuchMethodException | LinkageError olderServer) {
                return null;
            }
        }

        /** Runs a getter against the plugin's meta view; {@code null} when it cannot be read. */
        private Object read(Plugin plugin, Method getter) {
            try {
                Object meta = accessor.invoke(plugin);
                return meta == null ? null : getter.invoke(meta);
            } catch (ReflectiveOperationException | LinkageError broken) {
                return null;
            }
        }
    }
}
