package dev.xunknown.craftersban.proxy;

public interface ProxyLogger {
    void info(String message);

    void warn(String message);

    void error(String message, Throwable throwable);
}
