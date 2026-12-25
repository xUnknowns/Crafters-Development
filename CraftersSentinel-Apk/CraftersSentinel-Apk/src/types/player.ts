export type AccountType = "premium" | "cracked" | "bedrock";

export interface PlayerData {
  uuid: string;
  username: string;
  accountType: AccountType;
  authenticated: boolean;
  firstPlayedMs: number | null;
  playtimeMs: number | null;
  ip: string | null;
  alts: string[];
  /** Local timestamp of when this app first saw the player in the session. */
  sessionStartedAt: number;
}

export type PlayerFilter = "all" | "premium" | "cracked" | "unauthenticated";

export interface ServerProfile {
  serverId: string;
  token: string;
  serverName: string;
  lastConnectedAt: number | null;
}

export type ModerationAction = "force_login" | "reset_password" | "kick";
