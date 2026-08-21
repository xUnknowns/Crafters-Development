package dev.xunknown.craftersban.api;

/**
 * The main API entry point for CraftersBan.
 * Other plugins can use this to interact with the punishment system.
 */
public interface CraftersBanApi {

    /**
     * @return The data access object for punishments.
     */
    PunishmentRepository getPunishmentRepository();

}
