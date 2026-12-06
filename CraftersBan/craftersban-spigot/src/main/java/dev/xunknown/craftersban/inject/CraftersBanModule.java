package dev.xunknown.craftersban.inject;

import com.google.inject.AbstractModule;
import com.google.inject.Singleton;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.CraftersBanAPI;
import dev.xunknown.craftersban.api.CraftersBanAPIImpl;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.config.ConfigManager;
import dev.xunknown.craftersban.gate.BanGate;
import dev.xunknown.craftersban.gate.RustLockdownManager;
import dev.xunknown.craftersban.managers.DiscordWebhookManager;
import dev.xunknown.craftersban.managers.GeoIpManager;
import dev.xunknown.craftersban.managers.LockdownManager;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.managers.PunishmentManager;
import dev.xunknown.craftersban.managers.ShadowBanManager;
import dev.xunknown.craftersban.managers.TrackManager;
import dev.xunknown.craftersban.network.BackendNetworkBridge;
import dev.xunknown.craftersban.utils.UUIDFetcher;

public class CraftersBanModule extends AbstractModule {

    private final CraftersBan plugin;

    public CraftersBanModule(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void configure() {
        bind(CraftersBan.class).toInstance(plugin);
        bind(ConfigManager.class).toInstance(plugin.getConfigManager());

        // Repository & Rust Gate Bridge are built by CraftersBan.onEnable()
        bind(BanGate.class).toInstance(plugin.getBanGate());
        bind(PunishmentRepository.class).toInstance(plugin.getPunishmentRepository());

        bind(MessageManager.class).in(Singleton.class);
        bind(PunishmentManager.class).in(Singleton.class);
        bind(ShadowBanManager.class).in(Singleton.class);
        bind(TrackManager.class).in(Singleton.class);
        bind(UUIDFetcher.class).in(Singleton.class);
        bind(DiscordWebhookManager.class).in(Singleton.class);
        bind(LockdownManager.class).to(RustLockdownManager.class).in(Singleton.class);
        bind(GeoIpManager.class).in(Singleton.class);
        bind(BackendNetworkBridge.class).in(Singleton.class);

        bind(CraftersBanAPI.class).to(CraftersBanAPIImpl.class).in(Singleton.class);
    }
}
