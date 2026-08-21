package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
public class PlaceholderHook {

    private final boolean hasPAPI;

    @Inject
    public PlaceholderHook(CraftersStaffPlugin plugin) {
        this.hasPAPI = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    }

    public String parse(Player player, String text) {
        if (!hasPAPI || player == null || text == null) return text;
        try {
            Class<?> clazz = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method m = clazz.getMethod("setPlaceholders", Player.class, String.class);
            Object result = m.invoke(null, player, text);
            return result instanceof String ? (String) result : text;
        } catch (Exception e) {
            return text;
        }
    }

    public boolean hasPAPI() {
        return hasPAPI;
    }
}
