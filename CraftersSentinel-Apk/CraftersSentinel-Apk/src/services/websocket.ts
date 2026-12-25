import { App } from "@capacitor/app";
import { Capacitor } from "@capacitor/core";
import { RELAY_ENDPOINT, buildCommandMessage, parseRelayMessage } from "./protocol";
import type { ConnectionStatus, RelayCallbacks, RelayConnection } from "./relay";
import type { ModerationAction, PlayerData } from "../types/player";

export const PING_INTERVAL_MS = 25_000;
const BASE_BACKOFF_MS = 1_000;
const MAX_BACKOFF_MS = 30_000;
const FATAL_CLOSE_CODES = new Set([4001, 4003, 4401, 4403]);

export function buildRelayUrl(serverId: string, token: string): string {
  const url = new URL(RELAY_ENDPOINT);
  url.searchParams.set("serverId", serverId);
  url.searchParams.set("token", token);
  url.searchParams.set("role", "admin");
  return url.toString();
}

interface LifecycleHooks {
  onSuspend: () => void;
  onResume: () => void;
  onReconnectNow: () => void;
}

function registerLifecycleHooks(hooks: LifecycleHooks): () => void {
  const handleVisibility = () => {
    if (document.visibilityState === "hidden") hooks.onSuspend();
    else hooks.onResume();
  };
  const handleOffline = () => hooks.onSuspend();
  const handleOnline = () => hooks.onReconnectNow();

  document.addEventListener("visibilitychange", handleVisibility);
  window.addEventListener("offline", handleOffline);
  window.addEventListener("online", handleOnline);

  let removeNativeListener: (() => void) | null = null;
  if (Capacitor.isNativePlatform()) {
    void App.addListener("appStateChange", ({ isActive }) => {
      if (isActive) hooks.onResume();
      else hooks.onSuspend();
    })
      .then((listener) => {
        removeNativeListener = () => {
          void listener.remove();
        };
      })
      .catch(() => {
        // Native listener unavailable: the DOM visibility events still cover lifecycle changes.
      });
  }

  return () => {
    document.removeEventListener("visibilitychange", handleVisibility);
    window.removeEventListener("offline", handleOffline);
    window.removeEventListener("online", handleOnline);
    removeNativeListener?.();
  };
}

export class RelayClient implements RelayConnection {
  private socket: WebSocket | null = null;
  private pingTimer: ReturnType<typeof setInterval> | null = null;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;
  private attempt = 0;
  private failedOpens = 0;
  private everOpened = false;
  private warnedUnreachable = false;
  private active = false;
  private suspended = false;
  private readonly url: string;
  private readonly detachHooks: () => void;

  constructor(serverId: string, token: string, private readonly callbacks: RelayCallbacks) {
    this.url = buildRelayUrl(serverId, token);
    this.detachHooks = registerLifecycleHooks({
      onSuspend: () => this.suspend(),
      onResume: () => this.resume(),
      onReconnectNow: () => this.reconnectNow(),
    });
  }

  connect(): void {
    if (this.active) return;
    this.active = true;
    this.attempt = 0;
    this.failedOpens = 0;
    this.everOpened = false;
    this.warnedUnreachable = false;
    this.open("connecting");
  }

  close(): void {
    this.active = false;
    this.suspended = false;
    this.clearTimers();
    this.dropSocket();
    this.detachHooks();
    this.callbacks.onStatus("disconnected");
  }

  sendCommand(action: ModerationAction, player: Pick<PlayerData, "uuid" | "username">): boolean {
    if (!this.socket || this.socket.readyState !== WebSocket.OPEN) return false;
    this.socket.send(buildCommandMessage(action, player));
    return true;
  }

  private open(status: ConnectionStatus): void {
    this.clearTimers();
    this.callbacks.onStatus(status);

    let socket: WebSocket;
    try {
      socket = new WebSocket(this.url);
    } catch {
      this.scheduleReconnect();
      return;
    }
    this.socket = socket;

    socket.onopen = () => {
      if (this.socket !== socket) return;
      this.attempt = 0;
      this.failedOpens = 0;
      this.everOpened = true;
      this.warnedUnreachable = false;
      this.callbacks.onStatus("connected");
      this.startPing();
    };

    socket.onmessage = (message: MessageEvent) => {
      if (this.socket !== socket) return;
      if (typeof message.data !== "string") return;
      for (const event of parseRelayMessage(message.data)) {
        switch (event.kind) {
          case "snapshot":
            this.callbacks.onSnapshot(event.players);
            break;
          case "upsert":
            this.callbacks.onUpsert(event.player);
            break;
          case "remove":
            this.callbacks.onRemove({ uuid: event.uuid, username: event.username });
            break;
          case "notice":
            this.callbacks.onNotice(event.notice);
            break;
          case "pong":
            break;
          case "unknown":
            console.debug("[CraftersSentinel] Unhandled relay frame:", event.raw);
            break;
        }
      }
    };

    socket.onerror = () => {
      // The browser always follows a socket error with a close event, which drives the retry logic.
    };

    socket.onclose = (event: CloseEvent) => {
      if (this.socket !== socket) return;
      this.socket = null;
      this.stopPing();

      if (!this.active) {
        this.callbacks.onStatus("disconnected");
        return;
      }

      if (FATAL_CLOSE_CODES.has(event.code)) {
        this.active = false;
        this.callbacks.onNotice({
          level: "error",
          message:
            event.reason?.trim() ||
            "The relay rejected this connection. Check the Server ID and Secret Token.",
        });
        this.callbacks.onStatus("disconnected");
        return;
      }

      if (this.suspended) return;

      // The browser hides HTTP status from failed WebSocket upgrades (always
      // close code 1006), so a rejected token looks identical to being offline.
      // Warn once after repeated failures, then keep retrying in the background.
      this.failedOpens += 1;
      if (!this.everOpened && !this.warnedUnreachable && this.failedOpens >= 2) {
        this.warnedUnreachable = true;
        this.callbacks.onNotice({
          level: "error",
          message: "Could not reach the relay. Check the Server ID, Secret Token, and your connection.",
        });
      }

      this.scheduleReconnect();
    };
  }

  private scheduleReconnect(): void {
    if (!this.active || this.suspended) return;
    this.callbacks.onStatus("reconnecting");
    const backoff = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * 2 ** this.attempt);
    const delay = backoff + Math.random() * 400;
    this.attempt += 1;
    this.retryTimer = setTimeout(() => {
      this.retryTimer = null;
      if (this.active && !this.suspended) this.open("reconnecting");
    }, delay);
  }

  private suspend(): void {
    if (!this.active) return;
    this.suspended = true;
    this.clearTimers();
    this.dropSocket();
    this.callbacks.onStatus("reconnecting");
  }

  private resume(): void {
    if (!this.active || !this.suspended) return;
    this.suspended = false;
    this.attempt = 0;
    if (!this.socket) this.open("reconnecting");
  }

  private reconnectNow(): void {
    if (!this.active) return;
    if (document.visibilityState === "hidden") return;
    this.suspended = false;
    this.attempt = 0;
    if (!this.socket) this.open("reconnecting");
  }

  private dropSocket(): void {
    const socket = this.socket;
    this.socket = null;
    if (!socket) return;
    socket.onopen = null;
    socket.onmessage = null;
    socket.onclose = null;
    socket.onerror = null;
    try {
      socket.close(1000, "client suspended");
    } catch {
      // Socket was already closing or closed.
    }
  }

  private startPing(): void {
    this.stopPing();
    this.pingTimer = setInterval(() => {
      if (this.socket?.readyState === WebSocket.OPEN) {
        this.socket.send(JSON.stringify({ type: "ping" }));
      }
    }, PING_INTERVAL_MS);
  }

  private stopPing(): void {
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
  }

  private clearTimers(): void {
    this.stopPing();
    if (this.retryTimer) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
  }
}
