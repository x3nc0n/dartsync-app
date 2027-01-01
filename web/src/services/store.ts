import { getGame } from "../core/games";
import { context, teamCount, teamForPlayer, type MatchState } from "../core/match";
import { upgradeHits, upgradeSegment } from "../core/segments";
import type { MatchConfig, MatchEvent, Options, PlayerInfo } from "../core/types";

export const HISTORY_LIMIT = 300;
const PREFIX = "dartsync.";

export interface ProfileStats {
  games: number;
  /** Matches against at least one other player. */
  contested: number;
  wins: number;
  darts: number;
  x01Score: number;
  x01Darts: number;
  cricketMarks: number;
  cricketTurns: number;
  highTurn: number;
  ton: number;
  ton40: number;
  ton80: number;
  bestCheckout: number;
  busts: number;
  streak: number;
  bestStreak: number;
  hits: Record<number, number>;
  byGame: Record<string, { games: number; wins: number }>;
  countUpGames: number;
  countUpPoints: number;
}

export interface Profile {
  id: string;
  name: string;
  color: string;
  avatar: string;
  createdAt: number;
  stats: ProfileStats;
}

export interface HistoryEntry {
  id: string;
  gameId: string;
  at: number;
  seconds: number;
  options: Options;
  players: Pick<PlayerInfo, "id" | "name" | "color" | "avatar" | "bot">[];
  teams?: number[];
  winners: number[];
  results: string[];
}

export interface Settings {
  sound: boolean;
  voice: boolean;
  volume: number;
}

export interface SavedMatch {
  config: MatchConfig;
  events: MatchEvent[];
}

/** A venue server this device is paired with. */
export interface ServerLink {
  url: string;
  token: string;
  board: string;
  /** Identifies the server's data, so a new or wiped server isn't mistaken for the old one. */
  venue: string;
}

/** A change waiting to be sent to the venue server. */
export type SyncOp =
  /** `initial` only registers a player the server doesn't know, and never overwrites one. */
  | { type: "player"; player: Profile; initial?: boolean }
  | { type: "delete"; id: string }
  | { type: "history"; entry: HistoryEntry }
  | { type: "match"; config: MatchConfig; events: MatchEvent[]; endedAt: number };

export interface Backup {
  app: "dartsync";
  version: 1;
  profiles: Profile[];
  history: HistoryEntry[];
}

export interface KeyValue {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
}

export const emptyStats = (): ProfileStats => ({
  games: 0, contested: 0, wins: 0, darts: 0, x01Score: 0, x01Darts: 0, cricketMarks: 0, cricketTurns: 0,
  highTurn: 0, ton: 0, ton40: 0, ton80: 0, bestCheckout: 0, busts: 0, streak: 0, bestStreak: 0, hits: {}, byGame: {},
  countUpGames: 0, countUpPoints: 0,
});

const upgradeProfile = (p: Profile): Profile => ({ ...p, stats: { ...p.stats, hits: upgradeHits(p.stats.hits ?? {}) } });

/** Points per round (three darts) in 01. */
export const average = (s: ProfileStats) => (s.x01Darts ? (s.x01Score / s.x01Darts) * 3 : 0);
export const ppd = (s: ProfileStats) => (s.x01Darts ? s.x01Score / s.x01Darts : 0);
/** Points per game in Count Up. */
export const ppg = (s: ProfileStats) => (s.countUpGames ? s.countUpPoints / s.countUpGames : 0);
export const mpr = (s: ProfileStats) => (s.cricketTurns ? s.cricketMarks / s.cricketTurns : 0);
export const winRate = (s: ProfileStats) => (s.contested ? s.wins / s.contested : 0);

/** Fold one finished match into a profile's lifetime stats. */
export function addMatch(stats: ProfileStats, config: MatchConfig, match: MatchState, player: number): ProfileStats {
  const s = structuredClone(stats);
  const t = match.tally[player];
  const team = teamForPlayer(config, player);
  const contested = teamCount(config) > 1;
  const won = contested && (match.winners?.includes(team) ?? false) && match.winners!.length === 1;

  s.games++;
  s.darts += t.darts;
  s.busts += t.busts;
  const game = (s.byGame[config.gameId] ??= { games: 0, wins: 0 });
  game.games++;
  for (const [id, n] of Object.entries(t.hits)) s.hits[Number(id)] = (s.hits[Number(id)] ?? 0) + n;
  if (contested) {
    s.contested++;
    if (won) {
      s.wins++;
      game.wins++;
      s.streak++;
      s.bestStreak = Math.max(s.bestStreak, s.streak);
    } else {
      s.streak = 0;
    }
  }
  if (config.gameId === "x01") {
    s.x01Score += t.score;
    s.x01Darts += t.darts;
    s.highTurn = Math.max(s.highTurn, t.highTurn);
    s.ton += t.ton;
    s.ton40 += t.ton40;
    s.ton80 += t.ton80;
    const final = match.turns.at(-1);
    const finished = match.winners?.includes(team) && getGame("x01").standing(match.data, team, config.options) === 0;
    if (finished && final?.player === player) s.bestCheckout = Math.max(s.bestCheckout, final.score);
  }
  if (config.gameId === "cricket") {
    s.cricketMarks += t.marks;
    s.cricketTurns += t.turns;
  }
  if (config.gameId === "countup") {
    s.countUpGames++;
    s.countUpPoints += t.score;
  }
  return s;
}

export const matchId = (config: MatchConfig) => `${config.startedAt}-${config.seed}`;

export function historyEntry(config: MatchConfig, match: MatchState, endedAt: number): HistoryEntry {
  const game = getGame(config.gameId);
  return {
    id: matchId(config),
    gameId: config.gameId,
    at: config.startedAt,
    seconds: Math.max(0, Math.round((endedAt - config.startedAt) / 1000)),
    options: config.options,
    players: config.players,
    teams: config.teams,
    winners: match.winners!,
    results: config.players.map((_, i) => game.view(match.data, teamForPlayer(config, i), context(config, match)).main),
  };
}

export class Store {
  constructor(private kv: KeyValue) {}

  private read<T>(key: string, fallback: T): T {
    try {
      const raw = this.kv.getItem(PREFIX + key);
      return raw === null ? fallback : (JSON.parse(raw) as T);
    } catch {
      return fallback;
    }
  }

  /** Returns false when the device refuses the write, for example when storage is full. */
  private write(key: string, value: unknown): boolean {
    try {
      this.kv.setItem(PREFIX + key, JSON.stringify(value));
      return true;
    } catch {
      return false;
    }
  }

  profiles = () => this.read<Profile[]>("profiles", []).map(upgradeProfile);
  saveProfiles = (p: Profile[]) => this.write("profiles", p);
  history = () => this.read<HistoryEntry[]>("history", []);
  settings = (): Settings => ({ sound: true, voice: false, volume: 0.7, ...this.read<Partial<Settings>>("settings", {}) });
  saveSettings = (s: Settings) => this.write("settings", s);
  current = () => {
    const match = this.read<SavedMatch | null>("current", null);
    return match && { ...match, events: match.events.map(upgradeSegment) };
  };
  saveCurrent = (m: SavedMatch) => this.write("current", m);
  clearCurrent = () => this.kv.removeItem(PREFIX + "current");

  server = () => this.read<ServerLink | null>("server", null);
  outbox = () =>
    this.read<SyncOp[]>("outbox", []).map((op) =>
      op.type === "player"
        ? { ...op, player: upgradeProfile(op.player) }
        : op.type === "match"
          ? { ...op, events: op.events.map(upgradeSegment) }
          : op,
    );
  /** Called after a change is queued, so it can be sent straight away. */
  onQueued?: () => void;

  private queue(...ops: SyncOp[]) {
    if (!this.server()) return;
    this.write("outbox", [...this.outbox(), ...ops]);
    this.onQueued?.();
  }

  /**
   * Pair with a venue server and offer it everything on this device, which it ignores where already known.
   * Changes still waiting for the same venue go first, so that their matches are counted once.
   */
  link(server: ServerLink) {
    const pending = this.read<string>("venue", "") === server.venue ? this.outbox() : [];
    this.write("server", server);
    this.write("venue", server.venue);
    this.write("outbox", []);
    this.queue(
      ...pending,
      ...this.profiles().map((player): SyncOp => ({ type: "player", player, initial: true })),
      ...this.history().map((entry): SyncOp => ({ type: "history", entry })),
    );
  }

  /** Keeps the local copy of players and history. */
  unlink() {
    this.kv.removeItem(PREFIX + "server");
  }

  /** Drop the changes the server accepted, then adopt its players and history. */
  applySync(sent: number, profiles: Profile[], history: HistoryEntry[]): boolean {
    const rest = this.outbox().slice(sent);
    this.write("outbox", rest);
    // Anything queued while the request was in flight isn't reflected yet; adopt next time.
    if (rest.length) return false;
    this.saveProfiles(profiles.map((p) => ({ ...p, stats: { ...emptyStats(), ...p.stats } })));
    this.write("history", history.slice(0, HISTORY_LIMIT));
    return true;
  }

  addProfile(name: string, color: string, avatar: string): Profile {
    const profile: Profile = { id: crypto.randomUUID(), name, color, avatar, createdAt: Date.now(), stats: emptyStats() };
    this.saveProfiles([...this.profiles(), profile]);
    this.queue({ type: "player", player: profile });
    return profile;
  }

  updateProfile(id: string, changes: Partial<Pick<Profile, "name" | "color" | "avatar">>) {
    this.saveProfiles(this.profiles().map((p) => (p.id === id ? { ...p, ...changes } : p)));
    const player = this.profiles().find((p) => p.id === id);
    if (player) this.queue({ type: "player", player });
  }

  deleteProfile(id: string) {
    this.saveProfiles(this.profiles().filter((p) => p.id !== id));
    this.queue({ type: "delete", id });
  }

  /** Update lifetime stats and history. Recording the same match twice has no effect. */
  record(config: MatchConfig, match: MatchState, events: MatchEvent[]): boolean {
    if (!match.winners) return false;
    const id = matchId(config);
    const history = this.history();
    if (history.some((h) => h.id === id)) return false;
    const endedAt = Date.now();

    this.saveProfiles(
      this.profiles().map((profile) => {
        const i = config.players.findIndex((p) => p.id === profile.id);
        return i < 0 ? profile : { ...profile, stats: addMatch(profile.stats, config, match, i) };
      }),
    );

    const saved = this.write("history", [historyEntry(config, match, endedAt), ...history].slice(0, HISTORY_LIMIT));
    this.queue({ type: "match", config, events, endedAt });
    return saved;
  }

  backup(): Backup {
    return { app: "dartsync", version: 1, profiles: this.profiles(), history: this.history() };
  }

  /** Replace profiles and history with the contents of a backup file. */
  restore(text: string) {
    const data = JSON.parse(text) as Partial<Backup>;
    const profiles = data.profiles;
    const history = data.history;
    if (data.app !== "dartsync" || data.version !== 1 || !Array.isArray(profiles) || !Array.isArray(history)) {
      throw new Error("Not a DartSync backup file");
    }
    if (!profiles.every((p) => typeof p?.id === "string" && typeof p.name === "string" && p.stats)) {
      throw new Error("Backup has damaged player data");
    }
    if (!history.every((h) => typeof h?.id === "string" && Array.isArray(h.players) && Array.isArray(h.winners))) {
      throw new Error("Backup has damaged history");
    }
    const saved =
      this.saveProfiles(profiles.map((p) => ({ ...p, stats: { ...emptyStats(), ...p.stats } }))) &&
      this.write("history", history.slice(0, HISTORY_LIMIT));
    if (!saved) throw new Error("Not enough storage to restore this backup");
  }

  clearHistory() {
    this.kv.removeItem(PREFIX + "history");
    this.saveProfiles(this.profiles().map((p) => ({ ...p, stats: emptyStats() })));
  }

  /** Approximate bytes used by the app's data (UTF-16). */
  usage(): number {
    return ["profiles", "history", "settings", "current", "outbox"].reduce(
      (total, key) => total + (this.kv.getItem(PREFIX + key)?.length ?? 0) * 2,
      0,
    );
  }
}
