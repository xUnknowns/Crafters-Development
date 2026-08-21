package dev.xunknown.crafterslogin.hooks;

import com.github.games647.fastlogin.core.hooks.AuthPlugin;
import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;

public class CraftersLoginFastLoginHook implements AuthPlugin<Player> {
    
    private final CraftersLogin plugin;

    public CraftersLoginFastLoginHook(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean forceLogin(Player player) {
        // Ejecutamos el login en el hilo principal
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            plugin.getSessionManager().createSession(player.getUniqueId(), player.getAddress().getAddress().getHostAddress());
            plugin.setAuthenticated(player.getUniqueId(), true);
            player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("premium.auto-login"));
        });
        return true;
    }

    @Override
    public boolean forceRegister(Player player, String password) {
        // En CraftersLogin, el registro previo siempre es manual, pero si FastLogin fuerza,
        // lo aceptamos de igual modo como logueado para que juegue.
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            plugin.getSessionManager().createSession(player.getUniqueId(), player.getAddress().getAddress().getHostAddress());
            plugin.setAuthenticated(player.getUniqueId(), true);
            player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("premium.auto-login"));
        });
        return true;
    }
}
