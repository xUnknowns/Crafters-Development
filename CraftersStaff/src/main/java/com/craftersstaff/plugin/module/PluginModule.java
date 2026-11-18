package com.craftersstaff.plugin.module;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.*;
import com.craftersstaff.plugin.listeners.MultiverseListener;
import com.craftersstaff.plugin.network.StaffMessenger;
import com.craftersstaff.plugin.network.ModernMessenger;
import com.craftersstaff.plugin.network.LegacyMessenger;
import com.craftersstaff.plugin.utils.PlaceholderHook;
import com.craftersstaff.plugin.utils.UpdateChecker;
import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import com.google.inject.Singleton;
import org.bukkit.plugin.java.JavaPlugin;

public class PluginModule extends AbstractModule {

    private final CraftersStaffPlugin plugin;

    public PluginModule(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    protected void configure() {
        // Plugin core instances
        bind(CraftersStaffPlugin.class).toInstance(plugin);
        bind(JavaPlugin.class).toInstance(plugin);

        // Managers (todos inyectables via @Inject en su constructor)
        // The database has no Java binding: gate-core-rust owns the pool and the plugin reaches
        // it through RecordsClient, which needs the bridge and is therefore created by the plugin.
        bind(ConfigManager.class).asEagerSingleton();
        bind(StaffManager.class).asEagerSingleton();
        bind(AlertManager.class).asEagerSingleton();
        bind(TPSManager.class).asEagerSingleton();
        bind(DependencyManager.class).asEagerSingleton();
        bind(NoteManager.class).asEagerSingleton();
        bind(ReportManager.class).asEagerSingleton();
        bind(PlaceholderHook.class).asEagerSingleton();

        // CommandManager
        bind(com.craftersstaff.plugin.commands.api.CommandManager.class)
            .to(com.craftersstaff.plugin.commands.api.BukkitCommandManager.class)
            .asEagerSingleton();

        // Commands
        bind(com.craftersstaff.plugin.commands.StaffCommand.class).asEagerSingleton();

        // Listeners
        bind(MultiverseListener.class).asEagerSingleton();

        // Network Messenger: detección dinámica Velocity (Modern) vs BungeeCord (Legacy)
        try {
            Class.forName("org.bukkit.NamespacedKey");
            bind(StaffMessenger.class).to(ModernMessenger.class).asEagerSingleton();
        } catch (ClassNotFoundException e) {
            bind(StaffMessenger.class).to(LegacyMessenger.class).asEagerSingleton();
        }
    }

    /**
     * UpdateChecker requiere un segundo parámetro (resourceId) que Guice no puede
     * inyectar automáticamente. Usamos @Provides para crearlo manualmente.
     */
    @Provides
    @Singleton
    public UpdateChecker provideUpdateChecker(CraftersStaffPlugin plugin) {
        return new UpdateChecker(plugin, 132281);
    }
}
