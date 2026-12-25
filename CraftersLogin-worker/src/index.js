import { DurableObject } from "cloudflare:workers";

export default {
    async fetch(request, env) {
        const url = new URL(request.url);

        if (request.headers.get("Upgrade") !== "websocket") {
            return new Response("CraftersLogin Relay v1 - Online", { status: 200 });
        }

        const serverId = url.searchParams.get("serverId");
        const token = url.searchParams.get("token");
        const role = url.searchParams.get("role"); // "server" or "admin"

        if (!serverId || !token || (role !== "server" && role !== "admin")) {
            return new Response("Missing or invalid parameters (serverId, token, role)", { status: 400 });
        }

        const id = env.SERVER_ROOM.idFromName(serverId);
        const stub = env.SERVER_ROOM.get(id);

        return stub.fetch(request);
    },
};

export class CraftersLoginRoom extends DurableObject {
    async fetch(request) {
        const url = new URL(request.url);
        const role = url.searchParams.get("role");
        const token = url.searchParams.get("token");

        const savedToken = await this.ctx.storage.get("token");

        if (role === "server") {
            // Always update the stored token if the server owner changed it in sentinel.yml
            if (savedToken !== token) {
                await this.ctx.storage.put("token", token);
                // Disconnect any active admin sessions using the old revoked token
                for (const oldAdmin of this.ctx.getWebSockets("admin")) {
                    oldAdmin.close(4003, "Server authentication token rotated");
                }
            }
        } else if (role === "admin") {
            if (!savedToken || savedToken !== token) {
                return new Response("Invalid token or Minecraft server offline", { status: 403 });
            }
        }

        const pair = new WebSocketPair();
        const [client, server] = Object.values(pair);

        // Automatic WebSocket Hibernation (Zero idle cost on Free Plan)
        this.ctx.acceptWebSocket(server, [role]);

        return new Response(null, { status: 101, webSocket: client });
    }

    async webSocketMessage(ws, message) {
        // Reject oversized payloads (> 256 KB)
        if (typeof message === "string" && message.length > 262144) return;

        // Native keep-alive support
        if (message === "ping") {
            ws.send("pong");
            return;
        }

        const senderRole = this.ctx.getTags(ws)[0];

        if (senderRole === "server") {
            for (const adminWs of this.ctx.getWebSockets("admin")) {
                adminWs.send(message);
            }
        } else if (senderRole === "admin") {
            for (const serverWs of this.ctx.getWebSockets("server")) {
                serverWs.send(message);
            }
        }
    }

    async webSocketClose(ws, code, reason) {
        ws.close(code, reason);
    }
}