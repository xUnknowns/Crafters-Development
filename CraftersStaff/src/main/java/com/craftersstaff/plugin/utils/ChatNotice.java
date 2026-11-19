package com.craftersstaff.plugin.utils;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

/**
 * A clickable chat line, confined to a single file.
 *
 * <p>Bukkit's clickable components belong to the BungeeCord chat API, and Paper marks every
 * overload of it as deprecated in favour of Adventure. This plugin cannot use Adventure directly:
 * {@code net.kyori} is shaded and relocated so MiniMessage can travel inside the JAR, which puts
 * the server's own {@code Component} out of reach. Every deprecated call therefore lives here, next
 * to the plain-text fallback used when a server no longer ships the chat module.</p>
 */
@SuppressWarnings("deprecation")
public final class ChatNotice {

    private ChatNotice() {
    }

    /**
     * Sends one line that opens {@code url} when clicked.
     *
     * @param player receiver
     * @param text   already colourised text, legacy section codes
     * @param hover  tooltip, may be {@code null} or empty
     * @param url    page the click opens; also printed when components are unavailable
     */
    public static void sendOpenUrl(Player player, String text, String hover, String url) {
        TextComponent line = clickable(text, ClickEvent.Action.OPEN_URL, url);
        if (hover != null && !hover.isEmpty()) {
            line.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new TextComponent[]{new TextComponent(hover)}));
        }

        try {
            player.spigot().sendMessage(line);
        } catch (RuntimeException | LinkageError noChatComponents) {
            // The chat module is supplied by the proxy stack; without it the URL still has to
            // reach the operator, so it is printed as plain text.
            player.sendMessage(text + " " + url);
        }
    }

    /**
     * Sends the "previous / next" line that closes a paginated chat listing.
     *
     * @param player          receiver
     * @param previousText    label of the back link, already colourised; {@code null} for none
     * @param previousCommand command the back link runs, required with {@code previousText}
     * @param nextText        label of the forward link, already colourised; {@code null} for none
     * @param nextCommand     command the forward link runs, required with {@code nextText}
     */
    public static void sendNavigation(Player player, String previousText, String previousCommand,
                                      String nextText, String nextCommand) {
        if (previousText == null && nextText == null) {
            return;
        }

        TextComponent line = new TextComponent("");
        if (previousText != null) {
            line.addExtra(clickable(previousText, ClickEvent.Action.RUN_COMMAND, previousCommand));
        }
        if (nextText != null) {
            line.addExtra(clickable(nextText, ClickEvent.Action.RUN_COMMAND, nextCommand));
        }

        try {
            player.spigot().sendMessage(line);
        } catch (RuntimeException | LinkageError noChatComponents) {
            // Without the chat module the reader still has to know that more pages exist, so the
            // commands are printed where the links would have been.
            StringBuilder fallback = new StringBuilder();
            if (previousCommand != null) {
                fallback.append(previousCommand).append(' ');
            }
            if (nextCommand != null) {
                fallback.append(nextCommand);
            }
            player.sendMessage(fallback.toString().trim());
        }
    }

    /** A fragment that performs {@code action} with {@code value} when clicked. */
    private static TextComponent clickable(String text, ClickEvent.Action action, String value) {
        TextComponent fragment = new TextComponent(text);
        fragment.setClickEvent(new ClickEvent(action, value));
        return fragment;
    }
}
