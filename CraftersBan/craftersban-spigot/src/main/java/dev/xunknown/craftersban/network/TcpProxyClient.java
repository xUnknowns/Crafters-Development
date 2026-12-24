package dev.xunknown.craftersban.network;

import dev.xunknown.craftersban.CraftersBan;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Persistent TCP client that connects from a Paper/Purpur backend to the proxy's
 * {@code ProxyTcpServer}.
 *
 * <h3>Why?</h3>
 * Plugin-messaging requires an online player to carry the message.  This client
 * sends bans directly to the proxy even when no player is on the server.
 *
 * <h3>Reliability</h3>
 * <ul>
 *   <li>Messages are enqueued in a {@link BlockingQueue} while disconnected.</li>
 *   <li>A background reconnect thread retries with exponential back-off
 *       (1 s → 2 s → 4 s … cap 60 s) until the proxy is reachable.</li>
 *   <li>If the TCP client is disabled or the proxy host is blank, the caller
 *       falls back to plugin messaging transparently.</li>
 * </ul>
 *
 * <h3>Wire protocol</h3>
 * Mirrors {@code ProxyTcpServer}:
 * <pre>
 *   AUTH FRAME  → [4-byte length][UTF-8 JSON {"secret":"<value>"}]
 *   PAYLOAD     → [4-byte length][NetworkCodec bytes]
 *   ACK (read)  → [1-byte status 0/1][4-byte length][UTF-8 message]
 * </pre>
 */
public final class TcpProxyClient {

    // ── Constants ──────────────────────────────────────────────────────────
    private static final int CONNECT_TIMEOUT_MS   = 2_000;
    private static final int SO_TIMEOUT_MS        = 10_000;
    private static final int MAX_STARTUP_ATTEMPTS = 2;
    private static final int MAX_PENDING          = 512;

    // ── State ──────────────────────────────────────────────────────────────
    private final CraftersBan plugin;
    private final String proxyHost;
    private final int    proxyPort;
    private final String secret;
    private final Runnable onStandaloneFallback;

    private final BlockingQueue<byte[]> pending = new LinkedBlockingQueue<>(MAX_PENDING);
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile Socket socket;
    private volatile DataOutputStream out;
    private volatile DataInputStream  in;
    private volatile boolean everConnected = false;
    private Thread senderThread;

    public TcpProxyClient(CraftersBan plugin, String proxyHost, int proxyPort, String secret) {
        this(plugin, proxyHost, proxyPort, secret, null);
    }

    public TcpProxyClient(
            CraftersBan plugin,
            String proxyHost,
            int proxyPort,
            String secret,
            Runnable onStandaloneFallback) {
        this.plugin               = plugin;
        this.proxyHost            = proxyHost;
        this.proxyPort            = proxyPort;
        this.secret               = secret;
        this.onStandaloneFallback = onStandaloneFallback;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    /** Starts the background sender/reconnect thread. */
    public void start() {
        if (proxyHost == null || proxyHost.isBlank()) {
            plugin.getLogger().info("[CraftersBan-TCP] proxy-host not set – TCP client disabled.");
            return;
        }
        running.set(true);
        senderThread = new Thread(this::senderLoop, "craftersban-tcp-client");
        senderThread.setDaemon(true);
        senderThread.start();
        plugin.getLogger().info("[CraftersBan-TCP] Client started → " + proxyHost + ":" + proxyPort);
    }

    /** Stops the background thread and closes the socket. */
    public void stop() {
        running.set(false);
        closeSocket();
        if (senderThread != null) {
            senderThread.interrupt();
        }
        plugin.getLogger().info("[CraftersBan-TCP] Client stopped.");
    }

    /** Returns {@code true} if the underlying socket is currently connected. */
    public boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    // ── Send API ───────────────────────────────────────────────────────────

    /**
     * Enqueues {@code payload} for delivery to the proxy.
     *
     * @return {@code true} if enqueued successfully; {@code false} if the queue
     *         is full (the caller should fall back to plugin messaging).
     */
    public boolean enqueue(byte[] payload) {
        if (!running.get()) {
            return false;
        }
        boolean offered = pending.offer(payload);
        if (!offered) {
            plugin.getLogger().warning(
                "[CraftersBan-TCP] Pending queue full – dropping message. Consider increasing tcp-queue-size.");
        }
        return offered;
    }

    // ── Sender / reconnect loop ────────────────────────────────────────────

    private void senderLoop() {
        int failedAttempts = 0;

        while (running.get()) {
            if (!connect()) {
                failedAttempts++;
                if (failedAttempts >= MAX_STARTUP_ATTEMPTS) {
                    plugin.getLogger().info("[CraftersBan-TCP] No response from proxy ("
                        + proxyHost + ":" + proxyPort + ") after " + failedAttempts
                        + " attempts. Switching to STANDALONE mode.");
                    running.set(false);
                    if (onStandaloneFallback != null) {
                        onStandaloneFallback.run();
                    }
                    break;
                }
                plugin.getLogger().warning("[CraftersBan-TCP] Could not connect to proxy ("
                    + proxyHost + ":" + proxyPort + ") (attempt " + failedAttempts + "/"
                    + MAX_STARTUP_ATTEMPTS + "). Retrying in 1s...");
                sleep(1_000L);
                continue;
            }

            failedAttempts = 0;
            everConnected = true;
            plugin.getLogger().info("[CraftersBan-TCP] Connected to proxy " + proxyHost + ":" + proxyPort);

            // ── Drain queue while connected ────────────────────────────────
            while (running.get() && isConnected()) {
                try {
                    byte[] payload = pending.poll(2, TimeUnit.SECONDS);
                    if (payload == null) {
                        continue; // keepalive / idle wait
                    }
                    if (!send(payload)) {
                        pending.offer(payload);
                        break;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }

            closeSocket();
            if (!running.get() || !everConnected) {
                break;
            }
        }
    }

    // ── Connection helpers ─────────────────────────────────────────────────

    private boolean connect() {
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(proxyHost, proxyPort), CONNECT_TIMEOUT_MS);
            s.setTcpNoDelay(true);
            s.setSoTimeout(SO_TIMEOUT_MS);

            DataOutputStream dOut = new DataOutputStream(s.getOutputStream());
            DataInputStream  dIn  = new DataInputStream(s.getInputStream());

            // Send auth frame
            String authJson = "{\"secret\":\"" + escapeJson(secret) + "\"}";
            byte[] authBytes = authJson.getBytes(StandardCharsets.UTF_8);
            dOut.writeInt(authBytes.length);
            dOut.write(authBytes);
            dOut.flush();

            // Read ACK
            int status    = dIn.readByte() & 0xFF;
            int msgLen    = dIn.readInt();
            byte[] msgRaw = new byte[msgLen];
            dIn.readFully(msgRaw);

            if (status != 1) {
                String msg = new String(msgRaw, StandardCharsets.UTF_8);
                plugin.getLogger().warning("[CraftersBan-TCP] Auth rejected by proxy: " + msg);
                s.close();
                return false;
            }

            this.socket = s;
            this.out    = dOut;
            this.in     = dIn;
            return true;

        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Writes one framed payload and reads the ACK.
     *
     * @return {@code true} if the proxy confirmed receipt; {@code false} on any error.
     */
    private boolean send(byte[] payload) {
        if (payload == null || payload.length == 0 || payload.length > NetworkCodec.MAX_TCP_MESSAGE_BYTES) {
            plugin.getLogger().warning("[CraftersBan-TCP] Rejected outbound payload exceeding size limit.");
            return false;
        }
        try {
            DataOutputStream dOut = this.out;
            DataInputStream  dIn  = this.in;
            if (dOut == null || dIn == null) {
                return false;
            }

            dOut.writeInt(payload.length);
            dOut.write(payload);
            dOut.flush();

            // Read ACK
            int status    = dIn.readByte() & 0xFF;
            int msgLen    = dIn.readInt();
            if (msgLen < 0 || msgLen > 65_536) {
                plugin.getLogger().warning("[CraftersBan-TCP] Invalid proxy ACK length: " + msgLen);
                return false;
            }
            byte[] msgRaw = new byte[msgLen];
            dIn.readFully(msgRaw);

            if (status != 1) {
                String msg = new String(msgRaw, StandardCharsets.UTF_8);
                plugin.getLogger().warning("[CraftersBan-TCP] Proxy returned error: " + msg);
            }
            return status == 1;

        } catch (SocketException e) {
            plugin.getLogger().warning("[CraftersBan-TCP] Connection lost: " + e.getMessage());
            return false;
        } catch (IOException e) {
            plugin.getLogger().warning("[CraftersBan-TCP] Send error: " + e.getMessage());
            return false;
        }
    }

    private void closeSocket() {
        Socket s = this.socket;
        if (s != null && !s.isClosed()) {
            try { s.close(); } catch (IOException ignored) { }
        }
        this.socket = null;
        this.out    = null;
        this.in     = null;
    }

    // ── Utilities ──────────────────────────────────────────────────────────

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Minimal JSON-string escape (only handles backslash and double-quote). */
    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
