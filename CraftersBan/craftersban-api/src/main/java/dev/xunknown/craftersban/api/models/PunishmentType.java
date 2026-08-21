package dev.xunknown.craftersban.api.models;

public enum PunishmentType {
    BAN,
    MUTE,
    WARN,
    KICK,
    IP_BAN,
    IP_MUTE;

    public boolean isIpType() {
        return this == IP_BAN || this == IP_MUTE;
    }

    public boolean isMute() {
        return this == MUTE || this == IP_MUTE;
    }

    public boolean isBan() {
        return this == BAN || this == IP_BAN;
    }
}
