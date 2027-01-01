import { BUTTON, segment, type Segment, type SegmentId } from "./segments";
import { getGame } from "./games";
import { NEXT, type Context, type DartResult, type MatchConfig, type MatchEvent } from "./types";

export interface Tally {
  darts: number;
  turns: number;
  score: number;
  marks: number;
  highTurn: number;
  /** Turns of 100-139, 140-179 and 180. */
  ton: number;
  ton40: number;
  ton80: number;
  busts: number;
  /** Darts thrown per segment id, for heatmaps. */
  hits: Record<number, number>;
}

export interface Turn {
  player: number;
  round: number;
  darts: SegmentId[];
  score: number;
  marks: number;
  bust: boolean;
}

export interface MatchState {
  data: unknown;
  player: number;
  round: number;
  /** The turn in progress, or the finished one still waiting for NEXT. */
  turn: Turn;
  turnOver: boolean;
  /** Indexes of winning players, or teams when team mode is enabled. */
  winners: number[] | null;
  tally: Tally[];
  /** Completed turns, oldest first. */
  turns: Turn[];
  last?: { segment: Segment; result: DartResult; player: number };
  /** Announcement produced when a turn ends, such as a halving. */
  turnNote?: string;
}

const emptyTally = (): Tally => ({ darts: 0, turns: 0, score: 0, marks: 0, highTurn: 0, ton: 0, ton40: 0, ton80: 0, busts: 0, hits: {} });

function teamLabels(config: Pick<MatchConfig, "players" | "teams">): number[] {
  const assignments = config.teams;
  if (!assignments) return config.players.map((_, i) => i);
  if (assignments.length !== config.players.length || assignments.some((team) => !Number.isInteger(team) || team < 0)) {
    throw new Error("Invalid team assignment");
  }
  const labels = [...new Set(assignments)].sort((a, b) => a - b);
  if (labels.length < 2 || !labels.some((team) => assignments.filter((id) => id === team).length > 1)) {
    throw new Error("Teams need at least two groups and one team with multiple players");
  }
  return labels;
}

export function teamCount(config: Pick<MatchConfig, "players" | "teams">): number {
  return teamLabels(config).length;
}

export function teamForPlayer(config: Pick<MatchConfig, "players" | "teams">, player: number): number {
  return config.teams ? teamLabels(config).indexOf(config.teams[player]) : player;
}

export function teamMembers(config: Pick<MatchConfig, "players" | "teams">, team: number): number[] {
  return config.players.flatMap((_, player) => (teamForPlayer(config, player) === team ? [player] : []));
}

function gameConfig(config: MatchConfig): MatchConfig {
  if (!config.teams) return config;
  const members = Array.from({ length: teamCount(config) }, (_, team) => teamMembers(config, team));
  return { ...config, players: members.map((team) => config.players[team[0]]), teams: undefined };
}

export function context(config: MatchConfig, s: MatchState): Context {
  return { config: gameConfig(config), player: teamForPlayer(config, s.player), round: s.round, dart: s.turn.darts.length };
}

/** Rebuild the whole match from its events, which makes undo simply "drop the last event". */
export function replay(config: MatchConfig, events: readonly MatchEvent[]): MatchState {
  const game = getGame(config.gameId);
  const layout = config.teams
    ? Array.from({ length: teamCount(config) }, (_, team) => teamMembers(config, team))
    : config.players.map((_, player) => [player]);
  const count = layout.length;
  const limit = game.maxRounds(config.options, count);
  const newTurn = (player: number, round: number): Turn => ({ player, round, darts: [], score: 0, marks: 0, bust: false });
  const gameConf = gameConfig(config);
  const s: MatchState = {
    data: game.init(gameConf),
    player: 0,
    round: 1,
    turn: newTurn(0, 1),
    turnOver: false,
    winners: null,
    tally: config.players.map(emptyTally),
    turns: [],
  };
  let turnStart = structuredClone(s.data);
  const memberCursors = layout.map(() => 0);

  const isOut = (i: number) => game.isOut?.(s.data, i) ?? false;

  /** The next team still in the game, and whether that starts a new round. */
  const following = (): [number, boolean] => {
    for (let step = 1; step <= count; step++) {
      const current = teamForPlayer(config, s.player);
      const i = (current + step) % count;
      if (!isOut(i)) return [i, current + step >= count];
    }
    return [teamForPlayer(config, s.player), true];
  };

  const finishByStanding = () => {
    const values = layout.map((_, i) => (isOut(i) ? -Infinity : game.standing(s.data, i, config.options)));
    const best = Math.max(...values);
    s.winners = values.flatMap((v, i) => (v === best ? [i] : []));
  };

  const completeTurn = () => {
    s.turnOver = true;
    const t = s.tally[s.player];
    if (!s.turn.bust && !s.winners) {
      const end = game.endTurn?.(s.data, context(config, s));
      if (end) {
        if (end.winner !== undefined) s.winners = [end.winner];
        else if (end.finish) finishByStanding();
        if (end.note) s.turnNote = end.note;
      }
    }
    const total = s.turn.bust ? 0 : s.turn.score;
    t.turns++;
    t.score += total;
    if (!s.turn.bust) t.marks += s.turn.marks;
    t.highTurn = Math.max(t.highTurn, total);
    if (total >= 180) t.ton80++;
    else if (total >= 140) t.ton40++;
    else if (total >= 100) t.ton++;
    s.turns.push(s.turn);
    if (s.winners) return;
    const [, wraps] = following();
    if (limit && wraps && s.round >= limit) finishByStanding();
  };

  const advance = () => {
    if (!s.turnOver) completeTurn();
    if (s.winners) return;
    const currentTeam = teamForPlayer(config, s.player);
    memberCursors[currentTeam] = (memberCursors[currentTeam] + 1) % layout[currentTeam].length;
    const [nextTeam, wraps] = following();
    s.player = layout[nextTeam][memberCursors[nextTeam]];
    if (wraps) s.round++;
    s.turn = newTurn(s.player, s.round);
    s.turnOver = false;
    s.last = undefined;
    s.turnNote = undefined;
    turnStart = structuredClone(s.data);
  };

  for (const event of events) {
    if (s.winners) break;
    if (event === NEXT || event === BUTTON) {
      advance();
      continue;
    }
    // Darts registered after the turn ended are ignored until NEXT.
    if (s.turnOver) continue;

    const seg = segment(event);
    const result = game.dart(s.data, context(config, s), seg);
    const t = s.tally[s.player];
    t.darts++;
    t.hits[seg.id] = (t.hits[seg.id] ?? 0) + 1;
    s.turn.darts.push(seg.id);
    s.turn.score += result.score ?? 0;
    s.turn.marks += result.marks ?? 0;
    s.last = { segment: seg, result, player: s.player };

    if (result.bust) {
      s.turn.bust = true;
      t.busts++;
      s.data = structuredClone(turnStart);
    }
    if (result.winner !== undefined) s.winners = [result.winner];
    else if (result.finish) finishByStanding();
    if (s.winners || result.bust || result.endTurn || s.turn.darts.length >= 3) completeTurn();
  }
  return s;
}
