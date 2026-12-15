package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class PunishCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;

    
    @Inject
    public PunishCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.punish")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 2) {
            messageManager.sendComponent(sender, "errors.usage-punish");
            return true;
        }

        String targetName   = args[0];
        String templateName = args[1];

        // Load templates.yml (data folder first, then JAR fallback)
        YamlConfiguration cfg = loadTemplates();
        if (cfg == null) {
            messageManager.sendComponent(sender, "errors.database-error");
            return true;
        }

        // Search every list section for the requested template name
        for (String sectionKey : cfg.getKeys(false)) {
            List<?> entries = cfg.getList(sectionKey);
            if (entries == null) continue;
            for (Object entry : entries) {
                if (!(entry instanceof Map)) continue;
                Map<?, ?> tpl = (Map<?, ?>) entry;
                Object nameObj = tpl.get("name");
                if (nameObj == null || !nameObj.toString().equalsIgnoreCase(templateName)) continue;

                // Found the template — dispatch the appropriate sub-command
                String duration = tpl.containsKey("duration") ? tpl.get("duration").toString() : null;
                String reason   = tpl.containsKey("reason")   ? tpl.get("reason").toString()   : "";

                // Determine command from section key  (ban-templates → ban, mute-templates → mute, ...)
                String subCmd = sectionKey.replace("-templates", "");
                String cmdStr = buildCommand(subCmd, targetName, duration, reason);

                int total = entries.size();
                int step  = entries.indexOf(entry) + 1;

                Bukkit.dispatchCommand(sender, cmdStr);
                messageManager.sendComponent(sender, "punish.applied",
                    "%craftersban_step%",     String.valueOf(step),
                    "%craftersban_total%",    String.valueOf(total),
                    "%craftersban_template%", templateName,
                    "%craftersban_player%",   targetName);
                return true;
            }
        }

        // Template not found
        List<String> available = collectAllTemplateNames(cfg);
        messageManager.sendComponent(sender, "punish.template-not-found",
            "%craftersban_template%", templateName,
            "%craftersban_available%", String.join(", ", available));
        return true;
    }

    private String buildCommand(String subCmd, String target, String duration, String reason) {
        StringBuilder sb = new StringBuilder(subCmd).append(' ').append(target);
        if (duration != null && !duration.isEmpty()) sb.append(' ').append(duration);
        if (!reason.isEmpty()) sb.append(' ').append(reason);
        return sb.toString();
    }

    private List<String> collectAllTemplateNames(YamlConfiguration cfg) {
        List<String> names = new ArrayList<>();
        for (String key : cfg.getKeys(false)) {
            List<?> list = cfg.getList(key);
            if (list == null) continue;
            for (Object entry : list) {
                if (entry instanceof Map) {
                    Object n = ((Map<?, ?>) entry).get("name");
                    if (n != null) names.add(n.toString());
                }
            }
        }
        return names;
    }

    private YamlConfiguration loadTemplates() {
        File file = new File(plugin.getDataFolder(), "templates.yml");
        if (file.exists()) {
            return YamlConfiguration.loadConfiguration(file);
        }
        InputStream in = plugin.getResource("templates.yml");
        if (in == null) return null;
        return YamlConfiguration.loadConfiguration(new InputStreamReader(in));
    }
}

