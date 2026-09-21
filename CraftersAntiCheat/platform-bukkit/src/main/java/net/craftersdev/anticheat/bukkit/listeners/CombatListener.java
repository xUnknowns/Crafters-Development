package net.craftersdev.anticheat.bukkit.listeners;

import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.check.combat.KillAuraCheck;
import net.craftersdev.anticheat.core.check.combat.ReachCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;

import java.util.UUID;

public class CombatListener implements Listener {

    private final CraftersAntiCheatCore core;
    private final ReachCheck reachCheck;
    private final KillAuraCheck killAuraCheck;

    public CombatListener(CraftersAntiCheatCore core) {
        this.core = core;
        this.reachCheck = (ReachCheck) core.getCheckManager()
                .getCheck("Reach").orElseGet(ReachCheck::new);
        this.killAuraCheck = (KillAuraCheck) core.getCheckManager()
                .getCheck("KillAura").orElseGet(KillAuraCheck::new);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player damager)) {
            return;
        }
        Entity victim = event.getEntity();
        UUID damagerUuid = damager.getUniqueId();
        PlayerDataManager pdm = core.getPlayerDataManager();
        PlayerData data = (PlayerData) pdm.get(damagerUuid).orElse(null);
        if (data == null) {
            return;
        }

        Location damagerLoc = damager.getLocation();
        Location victimLoc = victim.getLocation();
        double dist3d = damagerLoc.distance(victimLoc);

        long nowNano = System.nanoTime();
        UUID victimUuid = victim.getUniqueId();

        reachCheck.checkReach(data, dist3d);
        killAuraCheck.onAttack(data, victimUuid, nowNano);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        Player damager = event.getPlayer();
        UUID damagerUuid = damager.getUniqueId();
        PlayerDataManager pdm = core.getPlayerDataManager();
        PlayerData data = (PlayerData) pdm.get(damagerUuid).orElse(null);
        if (data == null) {
            return;
        }
        Entity victim = event.getRightClicked();
        Location damagerLoc = damager.getLocation();
        Location victimLoc = victim.getLocation();
        double dist3d = damagerLoc.distance(victimLoc);
        reachCheck.checkReach(data, dist3d);
    }
}
