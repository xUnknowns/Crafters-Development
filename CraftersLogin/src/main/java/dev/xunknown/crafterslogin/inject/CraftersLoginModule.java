package dev.xunknown.crafterslogin.inject;

import com.google.inject.AbstractModule;
import com.google.inject.Singleton;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.SpawnManager;
import dev.xunknown.crafterslogin.network.NetworkSessionManager;
import dev.xunknown.crafterslogin.network.ProxyMessagingManager;

public class CraftersLoginModule extends AbstractModule {

    private final CraftersLogin plugin;
    private final DatabaseManager database;

    public CraftersLoginModule(CraftersLogin plugin, DatabaseManager database) {
        this.plugin = plugin;
        this.database = database;
    }

    @Override
    protected void configure() {
        // Plugin instance as singleton
        bind(CraftersLogin.class).toInstance(plugin);

        // DatabaseManager is already instantiated by DatabaseFactory — bind to instance at runtime
        bind(DatabaseManager.class).toInstance(database);
        // Managers
        bind(SpawnManager.class).in(Singleton.class);
        bind(dev.xunknown.crafterslogin.managers.StaffSecurityManager.class).in(Singleton.class);

        // Network
        bind(NetworkSessionManager.class).in(Singleton.class);
        bind(ProxyMessagingManager.class).in(Singleton.class);
    }
}
