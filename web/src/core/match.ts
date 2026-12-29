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
  /** Indexes of the winners once finished; more than one is a draw. */
  winners: number[] | null;
  tally: Tally[];
  /** Completed turns, oldest first. */
  turns: Turn[];
  last?: { segment: Segment; result: DartResult; player: number };
  /** Announcement produced when a turn ends, such as a halving. */
  turnNote?: string;
}

const emptyTally = (): Tally => ({ darts: 0, turns: 0, score: 0, marks: 0, highTurn: 0, ton: 0, ton40: 0, ton80: 0, busts: 0, hits: {} });

export function context(config: MatchConfig, s: MatchState): Context {
  return { config, player: s.player, round: s.round, dart: s.turn.darts.length };
}

/** Rebuild the whole match from its events, which makes undo simply "drop the last event". */
export function replay(config: MatchConfig, events: readonly MatchEvent[]): MatchState {
  const game = getGame(config.gameId);
  const count = config.players.length;
  const limit = game.maxRounds(config.options, count);
  const newTurn = (player: number, round: number): Turn => ({ player, round, darts: [], score: 0, marks: 0, bust: false });
  const s: MatchState = {
    data: game.init(config),
    player: 0,
    round: 1,
    turn: newTurn(0, 1),
    turnOver: false,
    winners: null,
    tally: config.players.map(emptyTally),
    turns: [],
  };
  let turnStart = structuredClone(s.data);

  const isOut = (i: number) => game.isOut?.(s.data, i) ?? false;

  /** The next player still in the game, and whether that starts a new round. */
  const following = (): [number, boolean] => {
    for (let step = 1; step <= count; step++) {
      const i = (s.player + step) % count;
      if (!isOut(i)) return [i, s.player + step >= count];
    }
    return [s.player, true];
  };

  const finishByStanding = () => {
    const values = config.players.map((_, i) => (isOut(i) ? -Infinity : game.standing(s.data, i, config.options)));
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
    const [next, wraps] = following();
    s.player = next;
    if (wraps) s.round++;
    s.turn = newTurn(next, s.round);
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
