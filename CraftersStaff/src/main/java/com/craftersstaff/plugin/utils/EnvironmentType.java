package com.craftersstaff.plugin.utils;

/**
 * Entornos de ejecución del plugin
 */
public enum EnvironmentType {
    /** Servidor standalone sin proxy */
    STANDALONE,
    /** Backend conectado a un proxy (BungeeCord/Velocity) */
    PROXY_BACKEND,
    /** Ejecutándose como proxy (BungeeCord/Velocity) - solo para módulo proxy */
    PROXY
}

