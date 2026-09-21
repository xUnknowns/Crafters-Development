const hoursAgo = (hours) => new Date(Date.now() - hours * 60 * 60 * 1000).toISOString();
const daysAgo = (days) => new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();

export const DEMO_PLAYERS = [
  {
    id: "demo-player-001",
    name: "NovaCrafter",
    uuid: "853c80ef-3c37-49fd-aa49-938b674adae6",
    is_premium: true,
    is_online: true,
    is_authenticated: true,
    login_method: "Microsoft",
    ip_address: "192.168.10.21",
    ip_history: ["192.168.10.21", "192.168.10.18"],
    last_seen: hoursAgo(0.15),
    created_date: daysAgo(2),
    avatar_color: "#8b5cf6",
  },
  {
    id: "demo-player-002",
    name: "RedstoneFox",
    uuid: "4566e69f-c907-48ee-8d71-d7ba5aa00d20",
    is_premium: true,
    is_online: true,
    is_authenticated: false,
    login_method: "Microsoft",
    ip_address: "192.168.10.34",
    ip_history: ["192.168.10.34"],
    last_seen: hoursAgo(0.7),
    created_date: daysAgo(6),
    avatar_color: "#ec4899",
  },
  {
    id: "demo-player-003",
    name: "CreeperByte",
    uuid: "ec561538-f3fd-461d-aff5-086b22154bce",
    is_premium: false,
    is_online: true,
    is_authenticated: true,
    login_method: "Offline",
    ip_address: "10.0.0.42",
    ip_history: ["10.0.0.42", "10.0.0.31", "10.0.0.12"],
    last_seen: hoursAgo(1.4),
    created_date: daysAgo(12),
    avatar_color: "#10b981",
  },
  {
    id: "demo-player-004",
    name: "PixelMiner",
    uuid: "8667ba71-b85a-4004-af54-457a9734eed7",
    is_premium: true,
    is_online: false,
    is_authenticated: false,
    login_method: "Microsoft",
    ip_address: "172.16.0.17",
    ip_history: ["172.16.0.17", "172.16.0.11"],
    last_seen: hoursAgo(4.2),
    created_date: daysAgo(19),
    avatar_color: "#f59e0b",
  },
  {
    id: "demo-player-005",
    name: "BlockArchitect",
    uuid: "b1b1e2e3-3b3b-4c4c-9d9d-1234567890ab",
    is_premium: false,
    is_online: false,
    is_authenticated: false,
    login_method: "Offline",
    ip_address: "192.168.1.77",
    ip_history: ["192.168.1.77"],
    last_seen: hoursAgo(9),
    created_date: daysAgo(27),
    avatar_color: "#06b6d4",
  },
  {
    id: "demo-player-006",
    name: "EnderPilot",
    uuid: "c3d4e5f6-7890-4abc-def0-1234567890cd",
    is_premium: true,
    is_online: true,
    is_authenticated: true,
    login_method: "Microsoft",
    ip_address: "10.10.0.8",
    ip_history: ["10.10.0.8", "10.10.0.4"],
    last_seen: hoursAgo(2.1),
    created_date: daysAgo(34),
    avatar_color: "#6366f1",
  },
  {
    id: "demo-player-007",
    name: "MossyGolem",
    uuid: "d4e5f607-8901-4bcd-ef01-2345678901de",
    is_premium: false,
    is_online: false,
    is_authenticated: false,
    login_method: "Offline",
    ip_address: "192.168.50.6",
    ip_history: ["192.168.50.6", "192.168.50.2"],
    last_seen: daysAgo(2),
    created_date: daysAgo(41),
    avatar_color: "#84cc16",
  },
  {
    id: "demo-player-008",
    name: "QuartzRunner",
    uuid: "e5f60718-9012-4cde-f012-3456789012ef",
    is_premium: true,
    is_online: false,
    is_authenticated: false,
    login_method: "Microsoft",
    ip_address: "172.20.4.19",
    ip_history: ["172.20.4.19"],
    last_seen: daysAgo(4),
    created_date: daysAgo(58),
    avatar_color: "#f97316",
  },
];

export const DEMO_SERVERS = [
  {
    id: "demo-server-001",
    name: "Crafters SMP",
    host: "demo.crafters.local",
    port: 25565,
    version: "1.21.4",
    is_online: true,
    players_online: 3,
    max_players: 50,
    motd: "A friendly survival world",
    last_seen: hoursAgo(0.1),
  },
  {
    id: "demo-server-002",
    name: "Creative Lab",
    host: "creative.crafters.local",
    port: 25566,
    version: "1.21.4",
    is_online: true,
    players_online: 2,
    max_players: 20,
    motd: "Build, test, and create",
    last_seen: hoursAgo(0.4),
  },
  {
    id: "demo-server-003",
    name: "Event Arena",
    host: "events.crafters.local",
    port: 25567,
    version: "1.20.6",
    is_online: false,
    players_online: 0,
    max_players: 100,
    motd: "Demo event server",
    last_seen: hoursAgo(10),
  },
];

export const DEMO_USER = {
  id: "demo-admin",
  name: "Demo Administrator",
  email: "demo@crafters.local",
  role: "admin",
};

export const DEMO_PUBLIC_SETTINGS = {
  mode: "local-demo",
  appName: "CraftersLogin",
  authentication: "disabled",
  externalRequests: false,
};

export function cloneDemoPlayers() {
  return DEMO_PLAYERS.map((player) => ({
    ...player,
    ip_history: [...(player.ip_history || [])],
  }));
}

export function cloneDemoServers() {
  return DEMO_SERVERS.map((server) => ({ ...server }));
}

function escapeSvg(value) {
  return String(value).replace(/[&<>"']/g, (character) => ({
    "&": "&amp;",
    "<": "&lt;",
    ">": "&gt;",
    '"': "&quot;",
    "'": "&apos;",
  }[character]));
}

export function localAvatarDataUrl(player, variant = "face-64") {
  const name = player?.name || "Player";
  const initials = name.split(/\s+/).map((part) => part[0]).join("").slice(0, 2).toUpperCase();
  const color = player?.avatar_color || "#8b5cf6";
  const isFull = variant.startsWith("full");
  const height = isFull ? 256 : 128;
  const body = isFull
    ? `<rect x="34" y="82" width="60" height="112" rx="12" fill="#334155"/><rect x="18" y="96" width="20" height="82" rx="8" fill="${color}"/><rect x="90" y="96" width="20" height="82" rx="8" fill="${color}"/><rect x="40" y="186" width="20" height="52" rx="8" fill="#1e293b"/><rect x="68" y="186" width="20" height="52" rx="8" fill="#1e293b"/>`
    : "";
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="${height}" viewBox="0 0 128 ${height}"><rect width="128" height="${height}" rx="18" fill="#171522"/><circle cx="64" cy="48" r="30" fill="${color}"/><path d="M40 48c0-19 10-30 24-30s24 11 24 30v9H40z" fill="#111827"/><circle cx="54" cy="51" r="4" fill="#fff"/><circle cx="74" cy="51" r="4" fill="#fff"/><path d="M53 66c7 5 15 5 22 0" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round"/>${body}${isFull ? "" : `<text x="64" y="112" text-anchor="middle" fill="#fff" font-family="Arial,sans-serif" font-size="13" font-weight="700">${escapeSvg(initials)}</text>`}</svg>`;
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`;
}
