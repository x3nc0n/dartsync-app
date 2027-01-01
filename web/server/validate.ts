/** Everything from the network is rebuilt field by field, so nothing unexpected is stored. */
import { GAMES } from "../src/core/games";
import { BUTTON, segment, upgradeHits, upgradeSegment } from "../src/core/segments";
import { NEXT, type MatchConfig, type MatchEvent, type Options, type PlayerInfo } from "../src/core/types";
import { emptyStats, type HistoryEntry, type Profile, type ProfileStats } from "../src/services/store";

const MAX_EVENTS = 5000;

export class Invalid extends Error {}

const fail = (what: string): never => {
  throw new Invalid(`Invalid ${what}`);
};

export const object = (v: unknown, what: string) =>
  v && typeof v === "object" && !Array.isArray(v) ? (v as Record<string, unknown>) : fail(what);
export const array = (v: unknown, what: string, max: number): unknown[] => (Array.isArray(v) && v.length <= max ? v : fail(what));
export const number = (v: unknown, what: string) => (typeof v === "number" && Number.isFinite(v) ? v : fail(what));

export function text(v: unknown, what: string, max = 64): string {
  const value = typeof v === "string" ? v.trim() : "";
  return value && value.length <= max ? value : fail(what);
}

const color = (v: unknown) => (typeof v === "string" && /^#[0-9a-f]{3,8}$/i.test(v) ? v : "#a9b1c3");

export function playerInfo(v: unknown): PlayerInfo {
  const p = object(v, "player");
  return {
    id: text(p.id, "player id"),
    name: text(p.name, "player name", 32),
    color: color(p.color),
    avatar: text(p.avatar, "avatar", 8),
    ...(typeof p.bot === "number" ? { bot: p.bot } : {}),
  };
}

function counts(v: unknown): Record<string, number> {
  return Object.fromEntries(
    Object.entries(object(v ?? {}, "counts")).flatMap(([k, n]) => (typeof n === "number" && Number.isFinite(n) ? [[k, n]] : [])),
  );
}

export function stats(v: unknown): ProfileStats {
  const source = object(v ?? {}, "stats");
  const result = emptyStats();
  for (const key of Object.keys(result) as (keyof ProfileStats)[]) {
    const value = source[key];
    if (key !== "hits" && key !== "byGame" && typeof value === "number" && Number.isFinite(value)) result[key] = value;
  }
  result.hits = upgradeHits(counts(source.hits));
  for (const [game, record] of Object.entries(object(source.byGame ?? {}, "stats"))) {
    if (!GAMES.some((g) => g.id === game)) continue;
    const { games = 0, wins = 0 } = counts(record);
    result.byGame[game] = { games, wins };
  }
  return result;
}

export function profile(v: unknown): Profile {
  const p = object(v, "player");
  const { id, name, color, avatar } = playerInfo({ ...p, bot: undefined });
  return { id, name, color, avatar, createdAt: typeof p.createdAt === "number" ? p.createdAt : Date.now(), stats: stats(p.stats) };
}

function options(v: unknown): Options {
  const entries = Object.entries(object(v, "options"));
  if (entries.length > 8 || !entries.every(([, o]) => typeof o === "number" || (typeof o === "string" && o.length <= 32))) fail("options");
  return Object.fromEntries(entries) as Options;
}

export function matchConfig(v: unknown): MatchConfig {
  const c = object(v, "match");
  const game = GAMES.find((g) => g.id === c.gameId) ?? fail("game");
  const players = array(c.players, "players", 8).map(playerInfo);
  if (!players.length) fail("players");
  const teams = c.teams === undefined ? undefined : teamAssignments(c.teams, players.length);
  return {
    gameId: game.id,
    options: options(c.options),
    players,
    teams,
    seed: number(c.seed, "seed"),
    startedAt: number(c.startedAt, "start time"),
  };
}

function teamAssignments(v: unknown, playerCount: number): number[] {
  const teams = array(v, "teams", 8);
  if (teams.length !== playerCount) fail("teams");
  const assignments = teams.map((team) =>
    typeof team === "number" && Number.isInteger(team) && team >= 0 ? team : fail("teams"),
  );
  const sizes = [...new Set(assignments)].map((team) => assignments.filter((id) => id === team).length);
  if (sizes.length < 2 || !sizes.some((size) => size > 1)) fail("teams");
  return assignments;
}

export function events(v: unknown): MatchEvent[] {
  return array(v, "events", MAX_EVENTS).map((e) => {
    const id = Number.isInteger(e) ? upgradeSegment(e as number) : NaN;
    return id === NEXT || id === BUTTON || segment(id).id === id ? id : fail("event");
  });
}

export function historyEntry(v: unknown): HistoryEntry {
  const h = object(v, "history");
  const players = array(h.players, "players", 8).map(playerInfo);
  const teams = h.teams === undefined ? undefined : teamAssignments(h.teams, players.length);
  const winners = array(h.winners, "winners", 8).map((w) => number(w, "winner"));
  const teamCount = teams ? new Set(teams).size : players.length;
  if (winners.some((winner) => !Number.isInteger(winner) || winner < 0 || winner >= teamCount)) fail("winner");
  return {
    id: text(h.id, "match id"),
    gameId: text(h.gameId, "game", 32),
    at: number(h.at, "time"),
    seconds: number(h.seconds, "duration"),
    options: options(h.options),
    players,
    teams,
    winners,
    results: array(h.results, "results", 8).map((r) => String(r).slice(0, 32)),
  };
}
