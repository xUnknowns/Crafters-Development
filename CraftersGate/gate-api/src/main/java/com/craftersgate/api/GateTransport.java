package com.craftersgate.api;

/**
 * Class-loader neutral entry point into the CraftersGate core.
 *
 * <p>Bukkit gives every plugin its own {@code PluginClassLoader}, so a satellite that embeds a
 * copy of {@code gate-api} does <em>not</em> share {@link CraftersGateApi} with the plugin that
 * published it: two identical classes loaded by two loaders are two different types, and
 * {@code ServicesManager} matches on the type object, not the name. A satellite would therefore
 * never find the registration.</p>
 *
 * <p>This interface exists to sidestep that entirely. Its single method only moves {@code byte[]},
 * which is a bootstrap type owned by the JVM, so a satellite can obtain it through
 * {@link Class#forName(String, boolean, ClassLoader)} using <em>CraftersGate's</em> loader and
 * invoke it without sharing a single application type. The payloads are exactly the v1 wire
 * format from {@code GateWire}, which the satellite does carry.</p>
 *
 * <pre>{@code
 * Plugin gate = getServer().getPluginManager().getPlugin("CraftersGate");
 * Class<?> type = Class.forName("com.craftersgate.api.GateTransport", true, gate.getClassLoader());
 * Object transport = getServer().getServicesManager().getRegistration(type).getProvider();
 * byte[] answer = (byte[]) type.getMethod("exchange", byte[].class).invoke(transport, request);
 * }</pre>
 *
 * <p>Unlike {@link CraftersGateApi#dispatch(GateEnvelope)}, this entry point never applies the
 * effects: the caller owns the handlers, so it owns the application. That is what lets a
 * satellite register {@code GateEffectHandler}s of its own domain.</p>
 */
public interface GateTransport {

    /**
     * Evaluates one encoded envelope and returns the encoded decision.
     *
     * <p>Never throws and never returns {@code null}. An unreadable request, an empty response or
     * a core that recovered from a panic all resolve to an encoded {@code CANCEL} with a
     * {@code gate.error.*} reason, so a broken bridge degrades into "nothing happens".</p>
     *
     * @param request bytes produced by {@code GateEnvelope#encode()}
     * @return bytes accepted by {@code GateDecision#decodeOrCancel(byte[])}
     */
    byte[] exchange(byte[] request);
}
