import { getGame } from "../core/games";
import { context, type MatchState } from "../core/match";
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
});

export const average = (s: ProfileStats) => (s.x01Darts ? (s.x01Score / s.x01Darts) * 3 : 0);
export const mpr = (s: ProfileStats) => (s.cricketTurns ? s.cricketMarks / s.cricketTurns : 0);
export const winRate = (s: ProfileStats) => (s.contested ? s.wins / s.contested : 0);

/** Fold one finished match into a profile's lifetime stats. */
export function addMatch(stats: ProfileStats, config: MatchConfig, match: MatchState, player: number): ProfileStats {
  const s = structuredClone(stats);
  const t = match.tally[player];
  const contested = config.players.length > 1;
  const won = contested && (match.winners?.includes(player) ?? false) && match.winners!.length === 1;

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
    const finished = match.winners?.includes(player) && getGame("x01").standing(match.data, player, config.options) === 0;
    if (finished && final?.player === player) s.bestCheckout = Math.max(s.bestCheckout, final.score);
  }
  if (config.gameId === "cricket") {
    s.cricketMarks += t.marks;
    s.cricketTurns += t.turns;
  }
  return s;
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

  profiles = () => this.read<Profile[]>("profiles", []);
  saveProfiles = (p: Profile[]) => this.write("profiles", p);
  history = () => this.read<HistoryEntry[]>("history", []);
  settings = (): Settings => ({ sound: true, voice: false, volume: 0.7, ...this.read<Partial<Settings>>("settings", {}) });
  saveSettings = (s: Settings) => this.write("settings", s);
  current = () => this.read<SavedMatch | null>("current", null);
  saveCurrent = (m: SavedMatch) => this.write("current", m);
  clearCurrent = () => this.kv.removeItem(PREFIX + "current");

  addProfile(name: string, color: string, avatar: string): Profile {
    const profile: Profile = { id: crypto.randomUUID(), name, color, avatar, createdAt: Date.now(), stats: emptyStats() };
    this.saveProfiles([...this.profiles(), profile]);
    return profile;
  }

  updateProfile(id: string, changes: Partial<Pick<Profile, "name" | "color" | "avatar">>) {
    this.saveProfiles(this.profiles().map((p) => (p.id === id ? { ...p, ...changes } : p)));
  }

  deleteProfile(id: string) {
    this.saveProfiles(this.profiles().filter((p) => p.id !== id));
  }

  /** Update lifetime stats and history. Recording the same match twice has no effect. */
  record(config: MatchConfig, match: MatchState): boolean {
    if (!match.winners) return false;
    const id = `${config.startedAt}-${config.seed}`;
    const history = this.history();
    if (history.some((h) => h.id === id)) return false;

    this.saveProfiles(
      this.profiles().map((profile) => {
        const i = config.players.findIndex((p) => p.id === profile.id);
        return i < 0 ? profile : { ...profile, stats: addMatch(profile.stats, config, match, i) };
      }),
    );

    const game = getGame(config.gameId);
    const entry: HistoryEntry = {
      id,
      gameId: config.gameId,
      at: config.startedAt,
      seconds: Math.round((Date.now() - config.startedAt) / 1000),
      options: config.options,
      players: config.players,
      winners: match.winners,
      results: config.players.map((_, i) => game.view(match.data, i, context(config, match)).main),
    };
    return this.write("history", [entry, ...history].slice(0, HISTORY_LIMIT));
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
    return ["profiles", "history", "settings", "current"].reduce(
      (total, key) => total + (this.kv.getItem(PREFIX + key)?.length ?? 0) * 2,
      0,
    );
  }
}
