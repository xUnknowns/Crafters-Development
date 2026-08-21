package com.github.games647.fastlogin.core.hooks;

public interface AuthPlugin<T> {
    boolean forceLogin(T player);
    boolean forceRegister(T player, String password);
}
