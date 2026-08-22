import { DurableObject } from "cloudflare:workers";

const jsonHeaders = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
};

// The endpoint is fixed by the product; secrets may still be overridden in Cloudflare.
const EMBEDDED_PLUGIN_SECRET = "CL-plugin-relay-7f4b2a9e6d1c8f3a0b5e2d9c6a1f4e8b";
const PAIRING_CODE_PATTERN = /^(?=.{16,48}$)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[^A-Za-z0-9])[\x21-\x7E]+$/;
const PAIRING_CODE_MIN_LENGTH = 16;
const PAIRING_CODE_MAX_LENGTH = 48;

function pluginSecret(env) {
  return String(env.PLUGIN_SECRET || EMBEDDED_PLUGIN_SECRET);
}

function isValidPairingCode(value) {
  const code = String(value || "");
  return code.length >= PAIRING_CODE_MIN_LENGTH
    && code.length <= PAIRING_CODE_MAX_LENGTH
    && PAIRING_CODE_PATTERN.test(code);
}

function json(body, status = 200, extra = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...jsonHeaders, ...extra },
  });
}

function corsHeaders(request, env) {
  const configured = env.CORS_ORIGIN || "*";
  const requestOrigin = request.headers.get("Origin");
  const allowOrigin = configured === "*" ? "*" : (requestOrigin === configured ? configured : configured);
  return {
    "access-control-allow-origin": allowOrigin,
    "access-control-allow-methods": "GET,POST,OPTIONS",
    "access-control-allow-headers": "content-type, authorization",
    "access-control-max-age": "86400",
  };
}

function base64UrlEncode(value) {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : value;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function base64UrlDecode(value) {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const padded = normalized + "=".repeat((4 - normalized.length % 4) % 4);
  const binary = atob(padded);
  const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
  return new TextDecoder().decode(bytes);
}

async function hmac(secret, input) {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  return new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(input)));
}

async function signAppToken(payload, secret) {
  const body = base64UrlEncode(JSON.stringify(payload));
  const signature = base64UrlEncode(await hmac(secret, body));
  return `${body}.${signature}`;
}

async function verifyAppToken(token, secret) {
  try {
    const [body, signature] = String(token || "").split(".");
    if (!body || !signature) return null;
    const expected = base64UrlEncode(await hmac(secret, body));
    if (expected.length !== signature.length) return null;
    let difference = 0;
    for (let index = 0; index < expected.length; index += 1) {
      difference |= expected.charCodeAt(index) ^ signature.charCodeAt(index);
    }
    if (difference !== 0) return null;
    const payload = JSON.parse(base64UrlDecode(body));
    if (payload.role !== "app" || !payload.server_id || Number(payload.exp) <= Date.now()) return null;
    return payload;
  } catch {
    return null;
  }
}

function readBearer(request) {
  const header = request.headers.get("Authorization") || "";
  return header.startsWith("Bearer ") ? header.slice(7).trim() : "";
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = corsHeaders(request, env);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    if (url.pathname === "/" && request.method === "GET") {
      return json({
        service: "crafterslogin-relay",
        status: "ok",
        protocol_version: 1,
        persistence: "none",
        websocket: "/ws",
      }, 200, cors);
    }

    if (url.pathname !== "/ws" || request.method !== "GET") {
      return json({ error: "not_found" }, 404, cors);
    }

    if ((request.headers.get("Upgrade") || "").toLowerCase() !== "websocket") {
      return json({ error: "websocket_upgrade_required" }, 426, cors);
    }

    const role = url.searchParams.get("role");
    const serverId = url.searchParams.get("server_id");
    const token = url.searchParams.get("token");
    const pairingCode = url.searchParams.get("code");

    if (!serverId || !["plugin", "app"].includes(role)) {
      return json({ error: "invalid_connection_parameters" }, 400, cors);
    }

    if (role === "plugin") {
      const suppliedSecret = readBearer(request);
      if (suppliedSecret !== pluginSecret(env)) {
        return json({ error: "plugin_unauthorized" }, 401, cors);
      }
    }

    let appClaims = null;
    if (role === "app" && token) {
      appClaims = await verifyAppToken(token, env.TOKEN_SIGNING_SECRET || "");
      if (!appClaims || appClaims.server_id !== serverId) {
        return json({ error: "app_unauthorized" }, 401, cors);
      }
    }
    if (role === "app" && !appClaims && !pairingCode) {
      return json({ error: "pairing_code_required" }, 401, cors);
    }

    const id = env.RELAY_ROOM.idFromName("global");
    const room = env.RELAY_ROOM.get(id);
    const headers = new Headers(request.headers);
    headers.set("x-relay-role", role);
    headers.set("x-relay-server-id", serverId);
    if (pairingCode) headers.set("x-relay-pairing-code", pairingCode);
    if (appClaims) headers.set("x-relay-app-token", token);
    return room.fetch(new Request(request, { headers }));
  },
};

export class RelayRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.env = env;
  }

  async fetch(request) {
    const role = request.headers.get("x-relay-role");
    const serverId = request.headers.get("x-relay-server-id");
    const pairingCode = request.headers.get("x-relay-pairing-code") || null;
    const appToken = request.headers.get("x-relay-app-token") || null;

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({
      role,
      serverId,
      pairingCode,
      appToken,
      connectedAt: Date.now(),
    });

    server.send(JSON.stringify({
      type: "connection.ready",
      protocol_version: 1,
      server_id: serverId,
      role,
      generated_at: new Date().toISOString(),
    }));

    return new Response(null, { status: 101, webSocket: client });
  }

  sockets(role, serverId) {
    return this.ctx.getWebSockets().filter((socket) => {
      const attachment = socket.deserializeAttachment();
      return attachment?.role === role && attachment?.serverId === serverId;
    });
  }

  send(socket, message) {
    try {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(message));
    } catch {
      // A closed socket is removed by the WebSocket close event.
    }
  }

  broadcast(role, serverId, message) {
    for (const socket of this.sockets(role, serverId)) this.send(socket, message);
  }

  broadcastAuthorizedApps(serverId, message) {
    for (const socket of this.sockets("app", serverId)) {
      const attachment = socket.deserializeAttachment() || {};
      if (attachment.appToken) this.send(socket, message);
    }
  }

  findPlugin(serverId, pairingCode = null) {
    return this.sockets("plugin", serverId).find((socket) => {
      if (!pairingCode) return true;
      const attachment = socket.deserializeAttachment();
      return attachment?.pairingCode === pairingCode
        && Number(attachment?.pairingExpiresAt || 0) > Date.now();
    }) || null;
  }

  async webSocketMessage(socket, rawMessage) {
    if (typeof rawMessage !== "string") return;
    let message;
    try {
      message = JSON.parse(rawMessage);
    } catch {
      this.send(socket, { type: "error", code: "invalid_json", message: "Invalid JSON message." });
      return;
    }

    const attachment = socket.deserializeAttachment() || {};
    const type = message?.type;
    const serverId = attachment.serverId;

    if (attachment.role === "plugin") {
      if (type === "pairing.created") {
        const code = String(message.code || "");
        if (!isValidPairingCode(code)) {
          this.send(socket, { type: "error", code: "invalid_pairing_code", message: "Pairing code must contain uppercase, lowercase, numeric, and symbol characters." });
          return;
        }
        socket.serializeAttachment({ ...attachment, pairingCode: code, pairingExpiresAt: Date.now() + 120000 });
        this.send(socket, { type: "pairing.ready", server_id: serverId, expires_at: new Date(Date.now() + 120000).toISOString() });
        return;
      }

      if (type === "pairing.rejected") {
        const code = String(message.code || "");
        for (const appSocket of this.sockets("app", serverId)) {
          const appAttachment = appSocket.deserializeAttachment() || {};
          if (appAttachment.pairingCode === code) this.send(appSocket, message);
        }
        return;
      }

      if (type === "pairing.accepted") {
        const code = String(message.code || "");
        const deviceId = String(message.device_id || "");
        if (!this.env.TOKEN_SIGNING_SECRET) {
          this.broadcast("app", serverId, { type: "error", code: "token_signing_secret_missing", message: "The Worker token signing secret is not configured." });
          return;
        }
        let approved = false;
        for (const appSocket of this.sockets("app", serverId)) {
          const appAttachment = appSocket.deserializeAttachment() || {};
          if (appAttachment.pairingCode !== code || appAttachment.deviceId !== deviceId) continue;
          approved = true;
          const token = await signAppToken({
            v: 1,
            role: "app",
            server_id: serverId,
            device_id: String(appAttachment.deviceId || "").slice(0, 128),
            iat: Date.now(),
            exp: Date.now() + 30 * 24 * 60 * 60 * 1000,
            jti: crypto.randomUUID(),
          }, this.env.TOKEN_SIGNING_SECRET);
          appSocket.serializeAttachment({ ...appAttachment, appToken: token, pairingCode: null });
          this.send(appSocket, {
            type: "pairing.accepted",
            protocol_version: 1,
            server_id: serverId,
            device_id: String(appAttachment.deviceId || "").slice(0, 128),
            app_token: token,
            generated_at: new Date().toISOString(),
          });
          break;
        }
        socket.serializeAttachment({ ...attachment, pairingCode: null, pairingExpiresAt: 0 });
        if (!approved) {
          this.send(socket, { type: "pairing.rejected", code, server_id: serverId, message: "The pairing device could not be matched." });
        }
        return;
      }

      if (type === "snapshot" || type === "player.updated" || type === "player.online" || type === "player.offline" || type === "server.status" || type === "command.result" || type === "error") {
        this.broadcastAuthorizedApps(serverId, message);
        return;
      }

      if (type === "heartbeat") {
        this.send(socket, { type: "heartbeat.ack", server_id: serverId, generated_at: new Date().toISOString() });
      }
      return;
    }

    if (attachment.role === "app") {
      if (type === "pair.request") {
        const code = String(message.code || attachment.pairingCode || "");
        if (!isValidPairingCode(code) || !String(message.device_id || "").trim()) {
          this.send(socket, { type: "pairing.rejected", code, server_id: serverId, message: "A valid pairing code and device ID are required." });
          return;
        }
        const pluginSocket = this.findPlugin(serverId, code);
        if (!pluginSocket) {
          this.send(socket, { type: "pairing.rejected", code, server_id: serverId, message: "No plugin pairing request is available for this code." });
          return;
        }
        socket.serializeAttachment({ ...attachment, pairingCode: code, deviceId: String(message.device_id || "").slice(0, 128) });
        this.send(pluginSocket, { type: "pairing.confirm", code, device_id: String(message.device_id || "").slice(0, 128), server_id: serverId, generated_at: new Date().toISOString() });
        this.send(socket, { type: "pairing.pending", server_id: serverId, generated_at: new Date().toISOString() });
        return;
      }

      if (!attachment.appToken && (type === "snapshot.request" || type === "command.force_close_session")) {
        this.send(socket, { type: "command.result", request_id: message.request_id || null, status: "rejected", code: "app_authorization_required", message: "Plugin approval is required before using server data or commands." });
        return;
      }

      if (type === "snapshot.request") {
        const pluginSocket = this.findPlugin(serverId);
        if (!pluginSocket) {
          this.send(socket, { type: "error", code: "plugin_offline", message: "The CraftersLogin plugin is offline." });
          return;
        }
        this.send(pluginSocket, { type: "snapshot.request", server_id: serverId, generated_at: new Date().toISOString() });
        return;
      }

      if (type === "command.force_close_session") {
        if (!message.request_id || !message.uuid || !message.username || !message.ip_address) {
          this.send(socket, { type: "command.result", request_id: message.request_id || null, status: "rejected", code: "invalid_command", message: "UUID, username, IP address, and request ID are required." });
          return;
        }
        const pluginSocket = this.findPlugin(serverId);
        if (!pluginSocket) {
          this.send(socket, { type: "command.result", request_id: message.request_id, status: "rejected", code: "plugin_offline", message: "The CraftersLogin plugin is offline." });
          return;
        }
        this.send(pluginSocket, { ...message, server_id: serverId, generated_at: new Date().toISOString() });
        this.send(socket, { type: "command.accepted", request_id: message.request_id, server_id: serverId, generated_at: new Date().toISOString() });
        return;
      }

      if (type === "heartbeat") {
        this.send(socket, { type: "heartbeat.ack", server_id: serverId, generated_at: new Date().toISOString() });
      }
    }
  }

  async webSocketClose(socket) {
    // No player data or command data is persisted. The socket attachment dies with the connection.
    try { socket.close(); } catch {}
  }
}