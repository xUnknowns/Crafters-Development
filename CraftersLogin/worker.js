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

// Global connection pool
const connectedSockets = new Set();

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

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    
    server.accept();
    
    const connection = {
      socket: server,
      role,
      serverId,
      pairingCode: pairingCode || null,
      appToken: token || null,
      connectedAt: Date.now(),
    };
    
    connectedSockets.add(connection);

    server.send(JSON.stringify({
      type: "connection.ready",
      protocol_version: 1,
      server_id: serverId,
      role,
      generated_at: new Date().toISOString(),
    }));

    server.addEventListener("message", async (event) => {
      try {
        const message = JSON.parse(event.data);
        const { type } = message;

        if (role === "plugin") {
          if (type === "pairing.created") {
            const secret = env.TOKEN_SIGNING_SECRET || "";
            const newToken = await signAppToken({ role: "app", server_id: serverId, exp: Date.now() + 1000 * 60 * 60 * 24 * 30 }, secret);
            
            for (const conn of connectedSockets) {
              if (conn.role === "app" && conn.serverId === serverId && conn.pairingCode === message.code) {
                conn.appToken = newToken;
                conn.pairingCode = null;
                conn.socket.send(JSON.stringify({
                  type: "pairing.accepted",
                  app_token: newToken,
                  server_id: serverId,
                }));
              }
            }
          } else {
            // Forward plugin messages to all apps connected to this server
            for (const conn of connectedSockets) {
              if (conn.role === "app" && conn.serverId === serverId && conn.appToken) {
                conn.socket.send(event.data);
              }
            }
          }
        } else if (role === "app") {
          if (type === "pair.request") {
            for (const conn of connectedSockets) {
              if (conn.role === "plugin" && conn.serverId === serverId) {
                conn.socket.send(JSON.stringify({
                  type: "pairing.confirm",
                  code: message.code,
                }));
              }
            }
          } else if (appClaims) {
            // Forward app commands to the plugin
            for (const conn of connectedSockets) {
              if (conn.role === "plugin" && conn.serverId === serverId) {
                conn.socket.send(event.data);
              }
            }
          }
        }
      } catch (err) {
        server.send(JSON.stringify({ type: "error", message: "Invalid message format." }));
      }
    });

    server.addEventListener("close", () => {
      connectedSockets.delete(connection);
    });
    
    server.addEventListener("error", () => {
      connectedSockets.delete(connection);
    });

    return new Response(null, { status: 101, webSocket: client });
  },
};
