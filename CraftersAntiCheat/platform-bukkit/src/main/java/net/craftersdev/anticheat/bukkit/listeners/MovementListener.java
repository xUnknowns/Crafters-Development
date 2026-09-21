package net.craftersdev.anticheat.bukkit.listeners;

import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.check.combat.AimbotCheck;
import net.craftersdev.anticheat.core.check.movement.FlyCheck;
import net.craftersdev.anticheat.core.check.movement.NoFallCheck;
import net.craftersdev.anticheat.core.check.movement.SpeedCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MovementListener implements Listener {

    private final CraftersAntiCheatCore core;
    private final ExecutorService asyncExecutor;

    private final Map<UUID, Location> lastLocations;
    private final Map<UUID, Boolean> lastGroundStates;
    private final Map<UUID, Integer> consecutiveAirTicks;

    private final SpeedCheck speedCheck;
    private final FlyCheck flyCheck;
    private final NoFallCheck noFallCheck;
    private final AimbotCheck aimbotCheck;

    public MovementListener(CraftersAntiCheatCore core) {
        this.core = core;
        this.asyncExecutor = Executors.newCachedThreadPool();
        this.lastLocations = new HashMap<>();
        this.lastGroundStates = new HashMap<>();
        this.consecutiveAirTicks = new HashMap<>();

        this.speedCheck = (SpeedCheck) core.getCheckManager()
                .getCheck("Speed").orElseGet(SpeedCheck::new);
        this.flyCheck = (FlyCheck) core.getCheckManager()
                .getCheck("Fly").orElseGet(FlyCheck::new);
        this.noFallCheck = (NoFallCheck) core.getCheckManager()
                .getCheck("NoFall").orElseGet(NoFallCheck::new);
        this.aimbotCheck = (AimbotCheck) core.getCheckManager()
                .getCheck("Aimbot").orElseGet(AimbotCheck::new);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Location from = event.getFrom();
        Location to = event.getTo();

        Location prev = lastLocations.get(uuid);
        lastLocations.put(uuid, to.clone());

        boolean lastOnGround = lastGroundStates.getOrDefault(uuid, Boolean.TRUE);
        boolean currentOnGround = computeOnGround(player, to);
        lastGroundStates.put(uuid, currentOnGround);

        int blocksBelowAir = computeBlocksBelowAir(to);

        if (!currentOnGround) {
            consecutiveAirTicks.merge(uuid, 1, Integer::sum);
        } else {
            consecutiveAirTicks.put(uuid, 0);
        }

        double deltaX = to.getX() - from.getX();
        double deltaZ = to.getZ() - from.getZ();
        double horizontalSpeed = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);

        double fallDistance = player.getFallDistance();
        int airTicks = consecutiveAirTicks.getOrDefault(uuid, 0);
        boolean hasBlockBelowWithin3 = blocksBelowAir < 3;
        boolean isInVehicle = player.isInsideVehicle();
        boolean flyingAllowed = player.getAllowFlight() || player.isFlying();
        boolean hasElytra = player.isGliding();

        float yawDelta = 0f;
        float pitchDelta = 0f;
        if (prev != null) {
            float prevYaw = prev.getYaw();
            float currYaw = to.getYaw();
            float prevPitch = prev.getPitch();
            float currPitch = to.getPitch();
            yawDelta = normalizeYawDelta(currYaw - prevYaw);
            pitchDelta = currPitch - prevPitch;
        }

        PlayerDataManager pdm = core.getPlayerDataManager();
        PlayerData data = (PlayerData) pdm.get(uuid).orElse(null);
        if (data == null) {
            return;
        }

        try {
            java.lang.reflect.Field pingField = PlayerData.class.getDeclaredField("ping");
            pingField.setAccessible(true);
            pingField.setInt(data, player.getPing());
        } catch (Exception ignored) {
        }

        final PlayerData finalData = data;
        final double finalSpeed = horizontalSpeed;
        final boolean finalOnGround = currentOnGround;
        final double finalFallDist = fallDistance;
        final boolean finalClientOnGround = player.isOnGround();
        final int finalBlocksBelowAir = blocksBelowAir;
        final int finalAirTicks = airTicks;
        final boolean finalHasBlockBelow = hasBlockBelowWithin3;
        final boolean finalFlyingAllowed = flyingAllowed;
        final boolean finalInVehicle = isInVehicle;
        final boolean finalHasElytra = hasElytra;
        final float finalYawDelta = yawDelta;
        final float finalPitchDelta = pitchDelta;

        asyncExecutor.submit(() -> {
            speedCheck.checkMovement(finalData, finalSpeed, finalOnGround, finalInVehicle, finalFlyingAllowed);
            flyCheck.checkAirTime(finalData, finalAirTicks, finalHasBlockBelow, finalFlyingAllowed, finalInVehicle, finalHasElytra);
            noFallCheck.checkNoFall(finalData, finalFallDist, finalClientOnGround, finalBlocksBelowAir);
            if (Math.abs(finalYawDelta) > 0.01f || Math.abs(finalPitchDelta) > 0.01f) {
                aimbotCheck.onRotation(finalData, finalYawDelta, finalPitchDelta);
            }
        });
    }

    private boolean computeOnGround(Player player, Location to) {
        Location check = to.clone().add(0, -0.01, 0);
        Block below = check.getBlock();
        Material type = below.getType();
        boolean blockSolid = type.isSolid() && !type.equals(Material.WATER) && !type.equals(Material.LAVA);
        return player.isOnGround() || blockSolid;
    }

    private int computeBlocksBelowAir(Location to) {
        int airCount = 0;
        for (int dy = 1; dy <= 3; dy++) {
            Location check = to.clone().add(0, -dy, 0);
            Block b = check.getBlock();
            Material t = b.getType();
            boolean isSolid = t.isSolid() && !t.equals(Material.WATER) && !t.equals(Material.LAVA);
            if (!isSolid && t.isAir()) {
                airCount++;
            } else if (!isSolid) {
                airCount++;
            } else {
                break;
            }
        }
        return airCount;
    }

    private float normalizeYawDelta(float delta) {
        while (delta > 180f) delta -= 360f;
        while (delta < -180f) delta += 360f;
        return delta;
    }

    public void shutdown() {
        asyncExecutor.shutdownNow();
        lastLocations.clear();
        lastGroundStates.clear();
        consecutiveAirTicks.clear();
    }
}
