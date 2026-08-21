package com.github.games647.fastlogin.core;

import com.github.games647.fastlogin.core.hooks.AuthPlugin;

public interface FastLoginCore<P, C, M> {
    void setAuthPluginHook(AuthPlugin<P> authPlugin);
}
