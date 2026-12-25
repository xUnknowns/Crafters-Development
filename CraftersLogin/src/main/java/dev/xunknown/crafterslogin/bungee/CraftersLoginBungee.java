package dev.xunknown.crafterslogin.bungee;

import dev.xunknown.crafterslogin.velocity.ProxyRustLoginBridge;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.event.ServerConnectedEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.scheduler.ScheduledTask;
import net.md_5.bungee.event.EventHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * BungeeCord / Waterfall bootstrap for CraftersLogin proxy mode, wired to CraftersGate Rust core.
 */
public final class CraftersLoginBungee extends Plugin implements Listener {

    private static final String VERSION = "3.1";
    private static final String CHANNEL_VERIFY = "crafterslogin:verify";
    private static final String CHANNEL_PREMIUM = "crafterslogin:premium";
    private static final String CHANNEL_AUTH_STATE = "crafterslogin:auth_state";

    private ProxyRustLoginBridge rustBridge;
    private ScheduledTask telemetryTask;
    private String proxyBrand;

    @Override
    public void onEnable() {
        Plugin gate = getProxy().getPluginManager().getPlugin("CraftersGate");
        if (gate == null) {
            getLogger().severe("[CraftersLogin] CraftersGate is required on BungeeCord/Waterfall.");
            return;
        }

        proxyBrand = detectProxyBrand();
        rustBridge = ProxyRustLoginBridge.connect(
                gate.getClass().getClassLoader(),
                getLogger()::info,
                getLogger()::severe);
        if (rustBridge == null) {
            getLogger().severe("[CraftersLogin] Could not initialize CraftersGate native core on " + proxyBrand + ".");
            return;
        }

        ensureDefaultFile("proxy-config.yml");
        ensureDefaultFile("messages-proxy.yml");

        rustBridge.configureStore(Collections.emptyMap(), getDataFolder().toPath());
        rustBridge.reportTelemetryConfig(VERSION, true);

        getProxy().registerChannel(CHANNEL_VERIFY);
        getProxy().registerChannel(CHANNEL_PREMIUM);
        getProxy().registerChannel(CHANNEL_AUTH_STATE);
        getProxy().getPluginManager().registerListener(this, this);

        telemetryTask = getProxy().getScheduler().schedule(
                this,
                () -> rustBridge.reportTelemetryStatus(VERSION, true, true),
                5, 5, TimeUnit.MINUTES);

        getLogger().info("[CraftersLogin] Enabled v" + VERSION + " on " + proxyBrand + " (CraftersGate Rust core).");
    }

    @Override
    public void onDisable() {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        getProxy().unregisterChannel(CHANNEL_VERIFY);
        getProxy().unregisterChannel(CHANNEL_PREMIUM);
        getProxy().unregisterChannel(CHANNEL_AUTH_STATE);
        if (rustBridge != null) {
            rustBridge.reportTelemetryStatus(VERSION, true, false);
        }
    }

    @EventHandler
    public void onServerConnected(ServerConnectedEvent event) {
        ProxiedPlayer player = event.getPlayer();
        Server server = event.getServer();
        if (player == null || server == null) return;

        getProxy().getScheduler().schedule(this, () -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(baos);
                out.writeUTF("proxy-present");
                out.writeUTF(player.getUniqueId().toString());
                out.writeUTF(player.getName());
                server.sendData(CHANNEL_VERIFY, baos.toByteArray());
            } catch (Exception ex) {
                getLogger().fine("[Verify] Failed sending proxy-present on " + proxyBrand + ": " + ex.getMessage());
            }
        }, 200, TimeUnit.MILLISECONDS);
    }

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        if (!(event.getSender() instanceof Server server)) {
            return;
        }
        String tag = event.getTag();
        if (!CHANNEL_VERIFY.equals(tag)) {
            return;
        }
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.getData()));
            String sub = in.readUTF();
            if ("ping".equals(sub)) {
                String uuid = in.readUTF();
                String name = in.readUTF();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(baos);
                out.writeUTF("pong");
                out.writeUTF(uuid);
                out.writeUTF(name);
                server.sendData(CHANNEL_VERIFY, baos.toByteArray());
            }
        } catch (Exception ex) {
            getLogger().fine("[Verify] Invalid verify packet: " + ex.getMessage());
        }
    }

    private void ensureDefaultFile(String name) {
        File dir = getDataFolder();
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File target = new File(dir, name);
        if (target.exists()) return;
        try (InputStream is = getResourceAsStream(name)) {
            if (is != null) {
                Files.copy(is, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ex) {
            getLogger().warning("[Config] Could not extract " + name + ": " + ex.getMessage());
        }
    }

    private String detectProxyBrand() {
        try {
            Class.forName("io.github.waterfallmc.waterfall.conf.WaterfallConfiguration");
            return "Waterfall";
        } catch (ClassNotFoundException ignored) {}
        String name = getProxy().getName();
        return name != null && name.toLowerCase().contains("waterfall") ? "Waterfall" : "BungeeCord";
    }
}
