package dev.xunknown.crafterslogin.models;

import java.util.UUID;

public class PlayerAccount {
    private int id;
    private String username;
    private String usernameLower;
    private UUID offlineUuid;
    private UUID mojangUuid;
    private String password;
    private boolean premium;
    private String email;
    private String lastIp;
    private String registrationIp;
    private boolean autoLoginEnabled;
    private long autoLoginUntil;
    private long lastSeen;
    private long registrationDate;
    private int totalLogins;
    private int failedAttempts;
    private String settings;
    private String totpSecret;
    private String secretAnswer;
    public PlayerAccount() {}

    public PlayerAccount(String username, UUID offlineUuid, String password, UUID mojangUuid, boolean premium) {
        this.username = username;
        this.usernameLower = username.toLowerCase();
        this.offlineUuid = offlineUuid;
        this.password = password;
        this.mojangUuid = mojangUuid;
        this.premium = premium;
    }

    public boolean isAutoLoginEnabled() { return autoLoginEnabled; }
    public void setAutoLoginEnabled(boolean enabled) { this.autoLoginEnabled = enabled; }

    public long getAutoLoginUntil() { return autoLoginUntil; }
    public void setAutoLoginUntil(long until) { this.autoLoginUntil = until; }

    public void setPremiumUuid(UUID uuid) {
        this.mojangUuid = uuid;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getUsernameLower() { return usernameLower; }
    public void setUsernameLower(String usernameLower) { this.usernameLower = usernameLower; }

    public UUID getOfflineUuid() { return offlineUuid; }
    public void setOfflineUuid(UUID offlineUuid) { this.offlineUuid = offlineUuid; }

    public UUID getMojangUuid() { return mojangUuid; }
    public void setMojangUuid(UUID mojangUuid) { this.mojangUuid = mojangUuid; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public boolean isPremium() { return premium; }
    public void setPremium(boolean premium) { this.premium = premium; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getLastIp() { return lastIp; }
    public void setLastIp(String lastIp) { this.lastIp = lastIp; }

    public String getRegistrationIp() { return registrationIp; }
    public void setRegistrationIp(String registrationIp) { this.registrationIp = registrationIp; }

    public long getLastSeen() { return lastSeen; }
    public void setLastSeen(long lastSeen) { this.lastSeen = lastSeen; }

    public long getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(long registrationDate) { this.registrationDate = registrationDate; }

    public int getTotalLogins() { return totalLogins; }
    public void setTotalLogins(int totalLogins) { this.totalLogins = totalLogins; }

    public int getFailedAttempts() { return failedAttempts; }
    public void setFailedAttempts(int failedAttempts) { this.failedAttempts = failedAttempts; }

    public String getSettings() { return settings; }
    public void setSettings(String settings) { this.settings = settings; }

    public String getTotpSecret() { return totpSecret; }
    public void setTotpSecret(String totpSecret) { this.totpSecret = totpSecret; }

    public String getSecretAnswer() { return secretAnswer; }
    public void setSecretAnswer(String secretAnswer) { this.secretAnswer = secretAnswer; }

    public UUID getEffectiveUuid() {
        return premium && mojangUuid != null ? mojangUuid : offlineUuid;
    }
}
