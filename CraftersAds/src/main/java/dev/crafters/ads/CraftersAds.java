package dev.crafters.ads;

import dev.crafters.ads.command.AdCommand;
import dev.crafters.ads.gui.GUIActionHandlers;
import dev.crafters.ads.gui.GUIListener;
import dev.crafters.ads.gui.MenuConfigManager;
import dev.crafters.ads.hook.CraftersAdsExpansion;
import dev.crafters.ads.listener.ChatInputListener;
import dev.crafters.ads.manager.AdManager;
import dev.crafters.ads.manager.MuteManager;
import dev.crafters.ads.storage.AdRepository;
import dev.crafters.ads.storage.MySQLDatabase;
import dev.crafters.ads.storage.SQLiteDatabase;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Logger;

public class CraftersAds extends JavaPlugin {

    private static CraftersAds instance;
    private static Logger logger;
    private AdRepository repository;
    private MenuConfigManager menuConfigManager;
    private MuteManager muteManager;

    @Override
    public void onEnable() {
        instance = this;
        logger = getLogger();

        // 1. Load Configurations
        saveDefaultConfig();
        
        menuConfigManager = new MenuConfigManager(this);
        menuConfigManager.load();
        
        setupDatabase();
        
        // 3. Register Managers
        AdManager adManager = new AdManager(this, repository);
        muteManager = new MuteManager(this);
        dev.crafters.ads.gui.ItemUtil.init(this);
        
        // 4. Register Commands & Listeners
        getCommand("ad").setExecutor(new AdCommand(this, adManager));
        getCommand("ad").setTabCompleter(new AdCommand(this, adManager));
        
        getCommand("adsadmin").setExecutor(new dev.crafters.ads.command.AdsAdminCommand(this));
        getCommand("adsadmin").setTabCompleter(new dev.crafters.ads.command.AdsAdminCommand(this));
        
        GUIListener guiListener = new GUIListener();
        getServer().getPluginManager().registerEvents(guiListener, this);
        
        ChatInputListener chatListener = new ChatInputListener(this, adManager);
        getServer().getPluginManager().registerEvents(chatListener, this);
        
        GUIActionHandlers.registerAll(this, guiListener, adManager, chatListener);
        
        // 5. Register PlaceholderAPI Expansion
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new CraftersAdsExpansion(this, repository).register();
            logger.info("PlaceholderAPI hooked successfully.");
        } else {
            logger.warning("PlaceholderAPI not found! Hover placeholders will not work.");
        }

        logger.info("CraftersAds has been enabled!");
    }

    @Override
    public void onDisable() {
        if (repository != null) {
            repository.close();
        }
        logger.info("CraftersAds has been disabled!");
    }

    public static CraftersAds getInstance() {
        return instance;
    }

    private void setupDatabase() {
        String dbType = getConfig().getString("database.type", "sqlite").toLowerCase();
        if (dbType.equals("mysql")) {
            logger.info("Initializing MySQL Database...");
            repository = new MySQLDatabase(this);
        } else {
            logger.info("Initializing SQLite Database...");
            repository = new SQLiteDatabase(this);
        }
        repository.initialize();
    }

    public AdRepository getRepository() {
        return repository;
    }

    public dev.crafters.ads.gui.MenuConfigManager getMenuConfigManager() {
        return menuConfigManager;
    }

    public MuteManager getMuteManager() {
        return muteManager;
    }
}
