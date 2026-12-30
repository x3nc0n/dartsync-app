/**
 * The venue's players, matches and boards. Lifetime stats aren't stored: they are each player's
 * starting stats plus every match the server has seen, replayed with the same rules the boards use.
 */
import { createHash, randomBytes, randomInt, randomUUID } from "node:crypto";
import { DatabaseSync } from "node:sqlite";
import { replay, type MatchState } from "../src/core/match";
import { upgradeHits, upgradeSegment } from "../src/core/segments";
import type { MatchConfig, MatchEvent } from "../src/core/types";
import {
  HISTORY_LIMIT,
  addMatch,
  emptyStats,
  historyEntry,
  matchId,
  type Backup,
  type HistoryEntry,
  type Profile,
  type ProfileStats,
} from "../src/services/store";
import * as valid from "./validate";

export const CODE_MINUTES = 10;
/** A board that hasn't been heard from for this long is shown as offline. */
const ONLINE_MS = 90_000;
const COLORS = ["#ff5a5f", "#2ec4b6", "#ffb703", "#9b5de5", "#00bbf9", "#f15bb5", "#80ed99", "#fb5607"];

export interface Board {
  id: string;
  name: string;
  platform: string;
  lastSeen: number;
  online: boolean;
  boardConnected: boolean;
  match: { config: MatchConfig; events: MatchEvent[] } | null;
}

interface PlayerRow {
  id: string;
  name: string;
  color: string;
  avatar: string;
  created_at: number;
  baseline: string;
  deleted: number;
}

interface StoredMatch {
  config: MatchConfig;
  endedAt: number;
  state: MatchState;
}

const hash = (value: string) => createHash("sha256").update(value).digest("hex");

// Rows written by earlier versions use the old segment numbers.
const storedStats = (json: string): ProfileStats => {
  const stats = JSON.parse(json) as ProfileStats;
  return { ...stats, hits: upgradeHits(stats.hits) };
};
const storedEvents = (json: string) => (JSON.parse(json) as MatchEvent[]).map(upgradeSegment);

/** Only what addMatch and historyEntry read, so finished matches stay small in memory. */
const slim = (state: MatchState): MatchState => ({ ...state, turns: state.turns.slice(-1), last: undefined });

function combine(a: ProfileStats, b: ProfileStats): ProfileStats {
  const result = structuredClone(a);
  for (const key of Object.keys(emptyStats()) as (keyof ProfileStats)[]) {
    if (key === "hits" || key === "byGame" || key === "streak") continue;
    const best = key === "highTurn" || key === "bestCheckout" || key === "bestStreak";
    result[key] = best ? Math.max(a[key], b[key]) : a[key] + b[key];
  }
  for (const [id, n] of Object.entries(b.hits)) result.hits[Number(id)] = (result.hits[Number(id)] ?? 0) + n;
  for (const [game, record] of Object.entries(b.byGame)) {
    const into = (result.byGame[game] ??= { games: 0, wins: 0 });
    into.games += record.games;
    into.wins += record.wins;
  }
  return result;
}

export class Venue {
  private db: DatabaseSync;
  readonly id: string;
  private codes = new Map<string, number>();
  private live = new Map<string, Pick<Board, "boardConnected" | "match">>();
  private replays = new Map<string, StoredMatch>();
  private cached?: Profile[];

  constructor(
    file: string,
    private now = () => Date.now(),
  ) {
    this.db = new DatabaseSync(file);
    this.db.exec(`
      PRAGMA journal_mode = WAL;
      CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS players (id TEXT PRIMARY KEY, name TEXT NOT NULL, color TEXT NOT NULL,
        avatar TEXT NOT NULL, created_at INTEGER NOT NULL, baseline TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0);
      CREATE TABLE IF NOT EXISTS aliases (old TEXT PRIMARY KEY, id TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS matches (id TEXT PRIMARY KEY, ended_at INTEGER NOT NULL, board_id TEXT,
        config TEXT NOT NULL, events TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS history (id TEXT PRIMARY KEY, at INTEGER NOT NULL, entry TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS boards (id TEXT PRIMARY KEY, name TEXT NOT NULL, platform TEXT NOT NULL,
        token TEXT NOT NULL UNIQUE, last_seen INTEGER NOT NULL);
    `);
    this.db.prepare("INSERT OR IGNORE INTO settings VALUES ('venue', ?)").run(randomUUID());
    this.id = (this.db.prepare("SELECT value FROM settings WHERE key = 'venue'").get() as { value: string }).value;
  }

  close() {
    this.db.close();
  }

  private transaction<T>(work: () => T): T {
    this.db.exec("BEGIN");
    try {
      const result = work();
      this.db.exec("COMMIT");
      return result;
    } catch (error) {
      this.db.exec("ROLLBACK");
      this.replays.clear();
      throw error;
    } finally {
      this.cached = undefined;
    }
  }

  // Boards

  pairingCode() {
    const code = String(randomInt(1_000_000)).padStart(6, "0");
    const expiresAt = this.now() + CODE_MINUTES * 60_000;
    this.codes.set(code, expiresAt);
    return { code, expiresAt };
  }

  /** Exchange a single-use code for a board's token. */
  pair(code: string, name: string, platform: string) {
    const expires = this.codes.get(code);
    this.codes.delete(code);
    if (!expires || expires < this.now()) return null;
    const token = randomBytes(32).toString("base64url");
    this.db.prepare("INSERT INTO boards VALUES (?, ?, ?, ?, ?)").run(randomUUID(), name, platform, hash(token), this.now());
    return { token, board: name, venue: this.id };
  }

  authenticate(token: string): string | null {
    const row = this.db.prepare("SELECT id FROM boards WHERE token = ?").get(hash(token)) as { id: string } | undefined;
    if (!row) return null;
    this.db.prepare("UPDATE boards SET last_seen = ? WHERE id = ?").run(this.now(), row.id);
    return row.id;
  }

  setLive(boardId: string, state: Pick<Board, "boardConnected" | "match">) {
    this.live.set(boardId, state);
  }

  boards(): Board[] {
    const rows = this.db.prepare("SELECT id, name, platform, last_seen FROM boards ORDER BY name").all() as unknown as {
      id: string;
      name: string;
      platform: string;
      last_seen: number;
    }[];
    return rows.map((b) => {
      const online = this.now() - b.last_seen < ONLINE_MS;
      const live = online ? this.live.get(b.id) : undefined;
      return {
        id: b.id,
        name: b.name,
        platform: b.platform,
        lastSeen: b.last_seen,
        online,
        boardConnected: live?.boardConnected ?? false,
        match: live?.match ?? null,
      };
    });
  }

  renameBoard(id: string, name: string) {
    this.db.prepare("UPDATE boards SET name = ? WHERE id = ?").run(name, id);
  }

  removeBoard(id: string) {
    this.db.prepare("DELETE FROM boards WHERE id = ?").run(id);
    this.live.delete(id);
  }

  // Sync

  private resolve(id: string): string {
    const row = this.db.prepare("SELECT id FROM aliases WHERE old = ?").get(id) as { id: string } | undefined;
    return row?.id ?? id;
  }

  private row(id: string) {
    return this.db.prepare("SELECT * FROM players WHERE id = ?").get(id) as unknown as PlayerRow | undefined;
  }

  private savePlayer(player: Profile, initial: boolean) {
    const id = this.resolve(player.id);
    const known = this.row(id);
    if (!known) {
      this.db
        .prepare("INSERT INTO players (id, name, color, avatar, created_at, baseline) VALUES (?, ?, ?, ?, ?, ?)")
        .run(id, player.name, player.color, player.avatar, player.createdAt, JSON.stringify(player.stats));
    } else if (!initial && id === player.id && !known.deleted) {
      this.db.prepare("UPDATE players SET name = ?, color = ?, avatar = ? WHERE id = ?").run(player.name, player.color, player.avatar, id);
    }
  }

  private addResult(config: MatchConfig, events: MatchEvent[], endedAt: number, boardId: string | null) {
    const id = matchId(config);
    // Already counted, or part of the history a board or backup brought with it.
    if (this.db.prepare("SELECT 1 FROM matches WHERE id = ? UNION SELECT 1 FROM history WHERE id = ?").get(id, id)) return;
    const state = replay(config, events);
    if (!state.winners) throw new valid.Invalid("Invalid unfinished match");
    this.db
      .prepare("INSERT INTO matches VALUES (?, ?, ?, ?, ?)")
      .run(id, endedAt, boardId, JSON.stringify(config), JSON.stringify(events));
    this.replays.set(id, { config, endedAt, state: slim(state) });
  }

  private addHistory(entry: HistoryEntry) {
    if (this.db.prepare("SELECT 1 FROM matches WHERE id = ?").get(entry.id)) return;
    this.db.prepare("INSERT OR IGNORE INTO history VALUES (?, ?, ?)").run(entry.id, entry.at, JSON.stringify(entry));
  }

  /** Apply a board's queued changes. A damaged one is skipped so that it can't block the rest forever. */
  apply(boardId: string | null, ops: unknown[]): number {
    let rejected = 0;
    this.transaction(() => {
      for (const raw of ops) {
        try {
          const op = valid.object(raw, "change");
          if (op.type === "player") this.savePlayer(valid.profile(op.player), op.initial === true);
          else if (op.type === "delete") this.deletePlayer(valid.text(op.id, "player id"));
          else if (op.type === "history") this.addHistory(valid.historyEntry(op.entry));
          else if (op.type === "match") {
            this.addResult(valid.matchConfig(op.config), valid.events(op.events), valid.number(op.endedAt, "time"), boardId);
          } else throw new valid.Invalid("Invalid change");
        } catch (error) {
          rejected++;
          console.warn("Skipped a change:", (error as Error).message);
        }
      }
    });
    return rejected;
  }

  // Players and results

  private matches(): StoredMatch[] {
    const rows = this.db.prepare("SELECT id, ended_at, config, events FROM matches ORDER BY ended_at, id").all() as unknown as {
      id: string;
      ended_at: number;
      config: string;
      events: string;
    }[];
    return rows.map((row) => {
      let match = this.replays.get(row.id);
      if (!match) {
        const config = JSON.parse(row.config) as MatchConfig;
        match = { config, endedAt: row.ended_at, state: slim(replay(config, storedEvents(row.events))) };
        this.replays.set(row.id, match);
      }
      return match;
    });
  }

  private aliases(): Map<string, string> {
    const rows = this.db.prepare("SELECT old, id FROM aliases").all() as unknown as { old: string; id: string }[];
    return new Map(rows.map((r) => [r.old, r.id]));
  }

  /** Current players with lifetime stats, or with stats from matches since a time only. */
  players(since?: number): Profile[] {
    if (since === undefined && this.cached) return this.cached;
    const rows = this.db.prepare("SELECT * FROM players WHERE deleted = 0 ORDER BY created_at, id").all() as unknown as PlayerRow[];
    const stats = new Map(rows.map((r) => [r.id, since === undefined ? storedStats(r.baseline) : emptyStats()]));
    const aliases = this.aliases();
    for (const { config, endedAt, state } of this.matches()) {
      if (since !== undefined && endedAt < since) continue;
      config.players.forEach((p, i) => {
        const id = aliases.get(p.id) ?? p.id;
        const current = stats.get(id);
        if (current) stats.set(id, addMatch(current, config, state, i));
      });
    }
    const players = rows.map((r) => ({
      id: r.id,
      name: r.name,
      color: r.color,
      avatar: r.avatar,
      createdAt: r.created_at,
      stats: stats.get(r.id)!,
    }));
    if (since === undefined) this.cached = players;
    return players;
  }

  /** Newest first, with merged players shown under the id that absorbed them. */
  history(limit = HISTORY_LIMIT): HistoryEntry[] {
    const aliases = this.aliases();
    const played = this.matches()
      .slice(-limit)
      .map(({ config, state, endedAt }) => historyEntry(config, state, endedAt));
    const imported = (this.db.prepare("SELECT entry FROM history ORDER BY at DESC LIMIT ?").all(limit) as unknown as { entry: string }[]).map(
      (r) => JSON.parse(r.entry) as HistoryEntry,
    );
    return [...played, ...imported]
      .sort((a, b) => b.at - a.at)
      .slice(0, limit)
      .map((entry) => ({ ...entry, players: entry.players.map((p) => ({ ...p, id: aliases.get(p.id) ?? p.id })) }));
  }

  totals() {
    const count = (sql: string, ...args: number[]) => (this.db.prepare(sql).get(...args) as { n: number }).n;
    const midnight = new Date(this.now());
    midnight.setHours(0, 0, 0, 0);
    return {
      players: count("SELECT COUNT(*) AS n FROM players WHERE deleted = 0"),
      matches: count("SELECT COUNT(*) AS n FROM matches") + count("SELECT COUNT(*) AS n FROM history"),
      today: count("SELECT COUNT(*) AS n FROM matches WHERE ended_at >= ?", midnight.getTime()),
    };
  }

  createPlayer(name: string) {
    const n = this.totals().players;
    this.savePlayer(
      { id: randomUUID(), name, color: COLORS[n % COLORS.length], avatar: "🎯", createdAt: this.now(), stats: emptyStats() },
      true,
    );
    this.cached = undefined;
  }

  renamePlayer(id: string, name: string) {
    this.db.prepare("UPDATE players SET name = ? WHERE id = ?").run(name, id);
    this.cached = undefined;
  }

  deletePlayer(id: string) {
    this.db.prepare("UPDATE players SET deleted = 1 WHERE id = ?").run(this.resolve(id));
    this.cached = undefined;
  }

  /** Fold a duplicate player into another, keeping the second player's name. */
  merge(from: string, into: string): boolean {
    const source = this.row(from);
    const target = this.row(into);
    if (from === into || !source || !target || source.deleted || target.deleted) return false;
    this.transaction(() => {
      const baseline = combine(storedStats(target.baseline), storedStats(source.baseline));
      this.db.prepare("UPDATE players SET baseline = ? WHERE id = ?").run(JSON.stringify(baseline), into);
      this.db.prepare("UPDATE aliases SET id = ? WHERE id = ?").run(into, from);
      this.db.prepare("INSERT OR REPLACE INTO aliases VALUES (?, ?)").run(from, into);
      this.db.prepare("DELETE FROM players WHERE id = ?").run(from);
    });
    return true;
  }

  /** Clear every game and reset lifetime stats, keeping players and boards. */
  reset() {
    this.transaction(() => {
      this.db.exec("DELETE FROM matches; DELETE FROM history");
      this.db.prepare("UPDATE players SET baseline = ?").run(JSON.stringify(emptyStats()));
      this.replays.clear();
    });
  }

  /** The same format the boards export, so it can be restored to a standalone device. */
  backup(): Backup {
    return { app: "dartsync", version: 1, profiles: this.players(), history: this.history() };
  }

  /** Add the players and games from a backup file. Anything already here is left alone. */
  import(backup: unknown) {
    const data = valid.object(backup, "backup");
    if (data.app !== "dartsync" || data.version !== 1) throw new valid.Invalid("Not a DartSync backup file");
    const players = valid.array(data.profiles, "backup players", 10_000).map(valid.profile);
    const history = valid.array(data.history, "backup history", 10_000).map(valid.historyEntry);
    this.transaction(() => {
      players.forEach((p) => this.savePlayer(p, true));
      history.forEach((h) => this.addHistory(h));
    });
  }
}
