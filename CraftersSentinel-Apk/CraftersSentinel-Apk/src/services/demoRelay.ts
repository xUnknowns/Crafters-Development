import type { ModerationAction, PlayerData } from "../types/player";
import { buildCommandMessage } from "./protocol";
import type { RelayCallbacks, RelayConnection } from "./relay";

export const DEMO_SERVER_ID = "demo";

export function isDemoServerId(serverId: string): boolean {
  return serverId.trim().toLowerCase() === DEMO_SERVER_ID;
}

const MINUTE = 60_000;
const HOUR = 3_600_000;

function buildRoster(now: number): PlayerData[] {
  return [
    {
      uuid: "b876ec32-e396-476b-a115-8438d83c67d4",
      username: "Technoblade",
      accountType: "premium",
      authenticated: true,
      firstPlayedMs: Date.UTC(2022, 10, 3),
      playtimeMs: 301 * HOUR + 42 * MINUTE,
      ip: "203.0.113.24",
      alts: ["TechnoAlt"],
      sessionStartedAt: now - 74 * MINUTE,
    },
    {
      uuid: "ec70bcaf-702f-4bb8-b48d-276fa52a780c",
      username: "Dream",
      accountType: "premium",
      authenticated: true,
      firstPlayedMs: Date.UTC(2023, 1, 18),
      playtimeMs: 128 * HOUR + 5 * MINUTE,
      ip: "198.51.100.42",
      alts: [],
      sessionStartedAt: now - 12 * MINUTE,
    },
    {
      uuid: "8e176c5a-c26d-4c14-8efe-77b598b8b3ea",
      username: "Skeppy",
      accountType: "cracked",
      authenticated: true,
      firstPlayedMs: Date.UTC(2024, 0, 8),
      playtimeMs: 14 * HOUR + 20 * MINUTE,
      ip: "198.51.100.77",
      alts: ["SkeppyAlt"],
      sessionStartedAt: now - 41 * MINUTE,
    },
    {
      uuid: "f327197b-e9dd-4491-82cd-6cef1d59346e",
      username: "Philza",
      accountType: "premium",
      authenticated: false,
      firstPlayedMs: Date.UTC(2023, 6, 22),
      playtimeMs: 96 * HOUR + 31 * MINUTE,
      ip: "203.0.113.51",
      alts: [],
      sessionStartedAt: now - 3 * MINUTE,
    },
    {
      uuid: "26bdff37-fec8-48f1-980f-66bf69ee751c",
      username: "BadBoyHalo",
      accountType: "cracked",
      authenticated: false,
      firstPlayedMs: Date.UTC(2024, 3, 2),
      playtimeMs: 6 * HOUR + 2 * MINUTE,
      ip: "203.0.113.90",
      alts: ["BadAlt", "HaloAlt"],
      sessionStartedAt: now - 38 * 1000,
    },
    {
      uuid: "e80e8194-323e-4142-9851-5e1bcb8a3508",
      username: "TommyInnit",
      accountType: "premium",
      authenticated: true,
      firstPlayedMs: Date.UTC(2022, 8, 14),
      playtimeMs: 57 * HOUR + 48 * MINUTE,
      ip: "198.51.100.13",
      alts: [],
      sessionStartedAt: now - 26 * MINUTE,
    },
    {
      uuid: "00000000-0000-0000-0009-01f5b0c4de21",
      username: "EnderWatcher",
      accountType: "bedrock",
      authenticated: true,
      firstPlayedMs: Date.UTC(2024, 6, 30),
      playtimeMs: 22 * HOUR + 9 * MINUTE,
      ip: "203.0.113.144",
      alts: [],
      sessionStartedAt: now - 9 * MINUTE,
    },
  ];
}

/**
 * Offline stand-in for the Cloudflare relay so the interface can be explored
 * without a live server. Selected explicitly by using server ID "demo".
 */
export class DemoRelay implements RelayConnection {
  private readonly timers = new Set<ReturnType<typeof setTimeout>>();
  private readonly players = new Map<string, PlayerData>();
  private closed = false;

  constructor(private readonly callbacks: RelayCallbacks) {}

  connect(): void {
    this.callbacks.onStatus("connecting");
    this.schedule(450, () => {
      this.callbacks.onStatus("connected");
    });
    this.schedule(850, () => {
      const roster = buildRoster(Date.now());
      this.players.clear();
      for (const player of roster) this.players.set(player.uuid, player);
      this.callbacks.onSnapshot(roster);
    });
    this.schedule(9_000, () => {
      this.patch("Philza", { authenticated: true });
    });
    this.schedule(16_000, () => {
      const now = Date.now();
      const joiner: PlayerData = {
        uuid: "d6ebd3e3-c0ef-4e5a-80db-6ee537115a17",
        username: "WilburSoot",
        accountType: "premium",
        authenticated: false,
        firstPlayedMs: Date.UTC(2023, 2, 11),
        playtimeMs: 41 * HOUR + 16 * MINUTE,
        ip: "203.0.113.207",
        alts: [],
        sessionStartedAt: now,
      };
      this.players.set(joiner.uuid, joiner);
      this.callbacks.onUpsert(joiner);
    });
    this.schedule(25_000, () => {
      const leaving = this.players.get("8e176c5a-c26d-4c14-8efe-77b598b8b3ea");
      if (!leaving) return;
      this.players.delete(leaving.uuid);
      this.callbacks.onRemove({ uuid: leaving.uuid, username: leaving.username });
    });
    this.schedule(34_000, () => {
      this.patch("WilburSoot", { authenticated: true });
    });
  }

  close(): void {
    this.closed = true;
    for (const timer of this.timers) clearTimeout(timer);
    this.timers.clear();
    this.callbacks.onStatus("disconnected");
  }

  sendCommand(action: ModerationAction, player: Pick<PlayerData, "uuid" | "username">): boolean {
    if (this.closed) return false;
    console.debug("[CraftersSentinel] demo command", buildCommandMessage(action, player));

    // Notices are delayed slightly so the app's own "command sent" toast is
    // replaced by the follow-up result instead of the other way around.
    if (action === "force_login") {
      this.schedule(450, () => {
        this.callbacks.onNotice({ level: "info", message: `Force Login sent to ${player.username}.` });
      });
      this.schedule(1_400, () => {
        if (this.patch(player.username, { authenticated: true })) {
          this.callbacks.onNotice({ level: "success", message: `${player.username} is now authenticated.` });
        }
      });
      return true;
    }

    if (action === "reset_password") {
      this.schedule(450, () => {
        this.callbacks.onNotice({
          level: "success",
          message: `Password reset requested for ${player.username}. They will be prompted in-game.`,
        });
      });
      return true;
    }

    const target = this.findByUsername(player.username);
    if (target) {
      this.players.delete(target.uuid);
      this.callbacks.onRemove({ uuid: target.uuid, username: target.username });
    }
    this.schedule(450, () => {
      this.callbacks.onNotice({ level: "success", message: `Kicked ${player.username} from the server.` });
    });
    return true;
  }

  private findByUsername(username: string): PlayerData | null {
    const needle = username.toLowerCase();
    for (const player of this.players.values()) {
      if (player.username.toLowerCase() === needle) return player;
    }
    return null;
  }

  private patch(username: string, changes: Partial<PlayerData>): boolean {
    const existing = this.findByUsername(username);
    if (!existing) return false;
    const next = { ...existing, ...changes };
    this.players.set(next.uuid, next);
    this.callbacks.onUpsert(next);
    return true;
  }

  private schedule(delayMs: number, task: () => void): void {
    const timer = setTimeout(() => {
      this.timers.delete(timer);
      if (!this.closed) task();
    }, delayMs);
    this.timers.add(timer);
  }
}
