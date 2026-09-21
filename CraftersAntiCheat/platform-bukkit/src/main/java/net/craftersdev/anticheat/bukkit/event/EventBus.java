package net.craftersdev.anticheat.bukkit.event;

import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.event.PlayerFlagEvent;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

public class EventBus {

    private final Plugin plugin;
    private final Consumer<FlagContext> flagForwarder;

    public EventBus(Plugin plugin, Consumer<FlagContext> flagForwarder) {
        this.plugin = plugin;
        this.flagForwarder = flagForwarder;
        registerCoreCallback();
    }

    private void registerCoreCallback() {
        AbstractCheck.onFlagCallback = (callbackData) -> {
            FlagContext ctx = new FlagContext(
                    callbackData.checkName(),
                    callbackData.category(),
                    callbackData.severity(),
                    callbackData.level(),
                    callbackData.trustImpact(),
                    callbackData.details(),
                    callbackData.playerData()
            );
            dispatchFlag(ctx);
        };
    }

    public void dispatchFlag(FlagContext ctx) {
        if (Bukkit.isPrimaryThread()) {
            fireAndForward(ctx);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> fireAndForward(ctx));
        }
    }

    private void fireAndForward(FlagContext ctx) {
        Player player = Bukkit.getPlayer(ctx.playerData().getUuid());
        if (player == null || !player.isOnline()) {
            return;
        }
        PlayerFlagEvent event = new PlayerFlagEvent(
                player,
                ctx.playerData(),
                ctx.checkName(),
                ctx.category(),
                ctx.severity(),
                ctx.level(),
                ctx.details()
        );
        Bukkit.getPluginManager().callEvent(event);
        if (!event.isCancelled()) {
            applyFlag(ctx);
            flagForwarder.accept(ctx);
        }
    }

    private void applyFlag(FlagContext ctx) {
        IPlayerData data = ctx.playerData();
        data.flag(
                ctx.checkName(),
                ctx.category(),
                ctx.level(),
                ctx.trustImpact(),
                ctx.severity(),
                ctx.details()
        );
    }
}
