package dev.xunknown.craftersban.proxy;

/**
 * Lightweight TCP server that runs inside the Proxy (Velocity / BungeeCord / Waterfall)
 * and accepts direct connections from Paper/Purpur backends.
 *
 * <h3>Why a dedicated TCP channel?</h3>
 * Minecraft plugin-messaging requires at least one player to be online to carry
 * the message through the proxy.  This server removes that restriction: backends
 * can notify the proxy about bans even when the network is empty.
 *
 * <h3>Wire protocol (framing)</h3>
 * <pre>
 *   [4 bytes big-endian int] – payload length N
 *   [N bytes]                – UTF-8 JSON (same {@link dev.xunknown.craftersban.network.NetworkPayload} schema)
 * </pre>
 *
 * <h3>Authentication</h3>
 * The first frame sent by a client must be a JSON object with a single field
 * {@code "secret"}.  If {@link ProxyConfig#getTcpSecret()} is non-blank the
 * server verifies it and closes unauthenticated connections immediately.
 *
 * <h3>Compatibility</h3>
 * Uses only {@code java.net} / {@code java.io} – no Netty or BungeeCord/
 * Velocity-specific APIs. Works on Java 17+ across Velocity 3.1+, BungeeCord 1.16+, and Waterfall.
 */
import dev.xunknown.craftersban.network.NetworkCodec;
import dev.xunknown.craftersban.network.NetworkPayload;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class ProxyTcpServer {

    // ── Constants ──────────────────────────────────────────────────────────
    /** Maximum accepted frame size (8 MiB). Protects against OOM attacks. */
    private static final int MAX_FRAME_BYTES = 8 * 1024 * 1024;

    // ── State ──────────────────────────────────────────────────────────────
    private final ProxyLogger logger;
    private final ProxyConfig config;
    /** Called on the thread-pool with every fully-parsed payload. */
    private final Consumer<NetworkPayload> payloadConsumer;

    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private ExecutorService workerPool;

    public ProxyTcpServer(ProxyLogger logger, ProxyConfig config, Consumer<NetworkPayload> payloadConsumer) {
        this.logger          = logger;
        this.config          = config;
        this.payloadConsumer = payloadConsumer;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    /**
     * Binds the server socket and starts accepting connections.
     *
     * @throws IOException if the port is already in use or cannot be bound.
     */
    public void start() throws IOException {
        if (!config.isTcpEnabled()) {
            logger.info("[CraftersBan-TCP] Internal TCP server disabled by config.");
            return;
        }

        int port = config.getTcpPort();
        // Bind only to loopback by default – backends connect via localhost.
        // If the proxy and all backends are on different machines, set tcp-bind-host
        // to 0.0.0.0 in proxy.yml.
        String bindHost = config.getTcpBindHost();
        InetAddress bindAddr = (bindHost == null || bindHost.isBlank() || bindHost.equals("localhost"))
            ? InetAddress.getLoopbackAddress()
            : InetAddress.getByName(bindHost);

        serverSocket = new ServerSocket(port, 50, bindAddr);
        running = true;

        // Pool: one thread per concurrent backend connection + small overhead.
        workerPool = Executors.newCachedThreadPool(runnable -> {
            Thread t = new Thread(runnable, "craftersban-tcp-worker");
            t.setDaemon(true);
            return t;
        });

        acceptThread = new Thread(this::acceptLoop, "craftersban-tcp-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();

        logger.info("[CraftersBan-TCP] Internal server listening on "
            + bindAddr.getHostAddress() + ":" + port);
    }

    /** Gracefully shuts down: stops accepting, closes all worker connections. */
    public void stop() {
        running = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) { }

        if (workerPool != null) {
            workerPool.shutdown();
            try {
                if (!workerPool.awaitTermination(3, TimeUnit.SECONDS)) {
                    workerPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                workerPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        logger.info("[CraftersBan-TCP] Internal server stopped.");
    }

    // ── Accept loop ────────────────────────────────────────────────────────

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                client.setTcpNoDelay(true);
                client.setSoTimeout(30_000); // 30 s read timeout
                workerPool.submit(() -> handleClient(client));
            } catch (SocketException e) {
                // Triggered by stop() closing the server socket – expected.
                if (running) {
                    logger.warn("[CraftersBan-TCP] Accept loop interrupted: " + e.getMessage());
                }
                break;
            } catch (IOException e) {
                if (running) {
                    logger.warn("[CraftersBan-TCP] Error accepting connection: " + e.getMessage());
                }
            }
        }
    }

    // ── Per-client handler ─────────────────────────────────────────────────

    private void handleClient(Socket socket) {
        String remoteAddr = socket.getInetAddress().getHostAddress();
        try (socket;
             DataInputStream in  = new DataInputStream(socket.getInputStream());
             DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {

            // ── Authenticate ──────────────────────────────────────────────
            if (!authenticate(in, remoteAddr)) {
                writeAck(out, false, "AUTH_FAILED");
                return;
            }
            writeAck(out, true, "AUTH_OK");

            // ── Read frames until the backend closes the connection ────────
            while (running && !socket.isClosed()) {
                NetworkPayload payload = readFrame(in);
                if (payload == null) {
                    break;
                }
                try {
                    payloadConsumer.accept(payload);
                    writeAck(out, true, "OK");
                } catch (Exception ex) {
                    logger.warn("[CraftersBan-TCP] Error processing payload from "
                        + remoteAddr + ": " + ex.getMessage());
                    writeAck(out, false, "PROCESSING_ERROR");
                }
            }

        } catch (EOFException ignored) {
            // Backend closed the connection cleanly.
        } catch (SocketException e) {
            if (running) {
                logger.warn("[CraftersBan-TCP] Connection reset by " + remoteAddr);
            }
        } catch (IOException e) {
            if (running) {
                logger.warn("[CraftersBan-TCP] I/O error with " + remoteAddr + ": " + e.getMessage());
            }
        }
    }

    // ── Authentication frame ───────────────────────────────────────────────

    /**
     * Reads the first frame and validates the secret.
     * If {@code tcp-secret} is blank in config, authentication is skipped.
     */
    private boolean authenticate(DataInputStream in, String remoteAddr) throws IOException {
        String secret = config.getTcpSecret();
        if (secret == null || secret.isBlank()) {
            // No secret configured – trust all loopback connections.
            return true;
        }

        byte[] frame = readRawFrame(in);
        if (frame == null) {
            return false;
        }

        String json = new String(frame, StandardCharsets.UTF_8).trim();
        try {
            com.google.gson.JsonObject obj = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (obj.has("secret") && obj.get("secret").getAsString().equals(secret)) {
                return true;
            }
        } catch (Exception e) {
            // Invalid JSON or missing fields
        }
        
        logger.warn("[CraftersBan-TCP] AUTH FAILED from " + remoteAddr);
        return false;
    }

    // ── Frame I/O helpers ──────────────────────────────────────────────────

    private NetworkPayload readFrame(DataInputStream in) throws IOException {
        byte[] raw = readRawFrame(in);
        if (raw == null) {
            return null;
        }
        NetworkCodec.DecodeOutcome outcome = NetworkCodec.decode(raw, MAX_FRAME_BYTES);
        if (!outcome.isValid()) {
            logger.warn("[CraftersBan-TCP] Rejected TCP payload: " + outcome.errorReason());
            return null;
        }
        return outcome.payload();
    }

    private byte[] readRawFrame(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length <= 0 || length > MAX_FRAME_BYTES) {
            logger.warn("[CraftersBan-TCP] Rejected frame with illegal length: " + length);
            return null;
        }
        byte[] data = new byte[length];
        in.readFully(data);
        return data;
    }

    /**
     * Sends a 1-byte status + UTF-8 message so the backend can confirm delivery.
     * {@code 1} = OK, {@code 0} = error.
     */
    private void writeAck(DataOutputStream out, boolean ok, String message) {
        try {
            byte[] msgBytes = message.getBytes(StandardCharsets.UTF_8);
            out.writeByte(ok ? 1 : 0);
            out.writeInt(msgBytes.length);
            out.write(msgBytes);
            out.flush();
        } catch (IOException ignored) { }
    }

    // ── Accessors ──────────────────────────────────────────────────────────

    public boolean isRunning() {
        return running;
    }
}
