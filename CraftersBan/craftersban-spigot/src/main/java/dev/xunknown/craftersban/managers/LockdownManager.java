package dev.xunknown.craftersban.managers;

import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;

public class LockdownManager {
    private Set<String> lockedServers = new HashSet<>();
    private boolean globalLockdown = false;
    private final Map<String, String> lockdownReasons = new HashMap<>();
    private final Map<String, String> lockdownStaff   = new HashMap<>();

    private boolean chatMuted = false;

    public boolean isChatMuted() {
        return chatMuted;
    }

    public void setChatMuted(boolean chatMuted) {
        this.chatMuted = chatMuted;
    }

    public boolean isGlobalLockdown() {
        return globalLockdown;
    }

    public void setGlobalLockdown(boolean lockdown) {
        this.globalLockdown = lockdown;
    }

    public boolean isServerLocked(String server) {
        return lockedServers.contains(server);
    }

    public void lockServer(String server) {
        lockedServers.add(server);
    }

    public void unlockServer(String server) {
        lockedServers.remove(server);
        lockdownReasons.remove(server);
        lockdownStaff.remove(server);
    }

    public Set<String> getLockedServers() {
        return new HashSet<>(lockedServers);
    }

    public String getLockdownReason(String server) {
        return lockdownReasons.getOrDefault(server, "");
    }

    public void setLockdownReason(String server, String reason) {
        lockdownReasons.put(server, reason);
    }

    public String getLockdownStaff(String server) {
        return lockdownStaff.getOrDefault(server, "CONSOLE");
    }

    public void setLockdownStaff(String server, String staffName) {
        lockdownStaff.put(server, staffName);
    }
}
