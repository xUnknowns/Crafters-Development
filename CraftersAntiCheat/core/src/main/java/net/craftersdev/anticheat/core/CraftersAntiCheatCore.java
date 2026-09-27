package net.craftersdev.anticheat.core;

import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.provider.CraftersAntiCheat;
import net.craftersdev.anticheat.core.check.CheckManager;
import net.craftersdev.anticheat.core.check.combat.AimbotCheck;
import net.craftersdev.anticheat.core.check.combat.KillAuraCheck;
import net.craftersdev.anticheat.core.check.combat.ReachCheck;
import net.craftersdev.anticheat.core.check.movement.FlyCheck;
import net.craftersdev.anticheat.core.check.movement.NoFallCheck;
import net.craftersdev.anticheat.core.check.movement.SpeedCheck;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import net.craftersdev.anticheat.core.lag.LagCompensation;
import net.craftersdev.anticheat.core.trust.TrustScoreManager;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public class CraftersAntiCheatCore implements CraftersAntiCheat {

    private static volatile CraftersAntiCheatCore instance;

    private final PlayerDataManager playerDataManager;
    private final CheckManager checkManager;
    private final TrustScoreManager trustScoreManager;
    private final LagCompensation lagCompensation;

    private volatile boolean loaded;

    private CraftersAntiCheatCore() {
        this.playerDataManager = new PlayerDataManager();
        this.checkManager = new CheckManager();
        this.trustScoreManager = new TrustScoreManager();
        this.lagCompensation = new LagCompensation();
        this.loaded = false;
    }

    public static CraftersAntiCheatCore getInstance() {
        CraftersAntiCheatCore ref = instance;
        if (ref == null) {
            synchronized (CraftersAntiCheatCore.class) {
                ref = instance;
                if (ref == null) {
                    instance = ref = new CraftersAntiCheatCore();
                }
            }
        }
        return ref;
    }

    public static void setInstance(CraftersAntiCheatCore core) {
        synchronized (CraftersAntiCheatCore.class) {
            instance = core;
        }
    }

    public boolean isLoaded() {
        return loaded;
    }

    public void init() {
        if (loaded) {
            return;
        }
        synchronized (this) {
            if (loaded) {
                return;
            }
            registerDefaultChecks();
            loaded = true;
        }
    }

    public void shutdown() {
        if (!loaded) {
            return;
        }
        synchronized (this) {
            if (!loaded) {
                return;
            }
            checkManager.clear();
            playerDataManager.clear();
            loaded = false;
        }
    }

    private void registerDefaultChecks() {
        checkManager.register(new SpeedCheck());
        checkManager.register(new FlyCheck());
        checkManager.register(new NoFallCheck());
        checkManager.register(new KillAuraCheck());
        checkManager.register(new ReachCheck());
        checkManager.register(new AimbotCheck());
    }

    public PlayerDataManager getPlayerDataManager() {
        return playerDataManager;
    }

    public CheckManager getCheckManager() {
        return checkManager;
    }

    public TrustScoreManager getTrustScoreManager() {
        return trustScoreManager;
    }

    public LagCompensation getLagCompensation() {
        return lagCompensation;
    }

    @Override
    public IPlayerData getPlayerData(UUID uuid) {
        return playerDataManager.get(uuid).orElse(null);
    }

    public Collection<IPlayerData> getAllPlayerData() {
        return playerDataManager.all();
    }

    @Override
    public Collection<ICheck> getChecks() {
        return checkManager.getChecks();
    }

    @Override
    public Optional<ICheck> getCheck(String name) {
        return checkManager.getCheck(name);
    }

    @Override
    public void reload() {
        for (ICheck check : checkManager.getChecks()) {
            if (check instanceof AbstractCheck abs) {
                abs.resetBuffer();
            }
        }
    }

    @Override
    public double getTrustScore(java.util.UUID uuid) {
        IPlayerData data = getPlayerData(uuid);
        if (data == null) {
            return 100.0;
        }
        return data.getTrustScore();
    }

    @Override
    public int getViolations(java.util.UUID uuid, net.craftersdev.anticheat.api.check.CheckCategory category) {
        IPlayerData data = getPlayerData(uuid);
        if (data == null) {
            return 0;
        }
        return data.getViolationsByCategory().getOrDefault(category, 0);
    }

    @Override
    public int getTotalViolations(java.util.UUID uuid) {
        IPlayerData data = getPlayerData(uuid);
        if (data == null) {
            return 0;
        }
        return data.getTotalViolations();
    }

    @Override
    public String getStatus(java.util.UUID uuid) {
        double trust = getTrustScore(uuid);
        if (trust >= 90.0) return "CLEAN";
        if (trust >= 70.0) return "WATCHING";
        if (trust >= 40.0) return "FLAGGED";
        return "PUNISHED";
    }

    @Override
    public boolean isFlagged(java.util.UUID uuid) {
        IPlayerData data = getPlayerData(uuid);
        if (data == null) {
            return false;
        }
        return data.getTotalViolations() > 0;
    }

}
