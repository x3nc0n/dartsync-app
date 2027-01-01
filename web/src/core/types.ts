import type { Segment, SegmentId } from "./segments";

export interface PlayerInfo {
  /** Profile id; guests and computer players have ids that are never saved. */
  id: string;
  name: string;
  color: string;
  avatar: string;
  /** Computer skill level 1-3; undefined for humans. */
  bot?: number;
}

export type Options = Record<string, string | number>;

export interface MatchConfig {
  gameId: string;
  options: Options;
  players: PlayerInfo[];
  /** Team id for each player; absent means individual play. */
  teams?: number[];
  seed: number;
  startedAt: number;
}

/** A thrown segment id, or NEXT when the player change button was pressed. */
export type MatchEvent = number;
export const NEXT: MatchEvent = -1;

export interface OptionSpec {
  key: string;
  label: string;
  choices: { value: string | number; label: string }[];
  default: string | number;
}

export interface Context {
  config: MatchConfig;
  /** Index of the player throwing. */
  player: number;
  /** 1-based round number. */
  round: number;
  /** 0-based dart number within the turn. */
  dart: number;
}

export interface DartResult {
  /** Points this dart is worth in the game, for stats and turn totals. */
  score?: number;
  /** Cricket-style marks, for MPR. */
  marks?: number;
  /** Restores the game to the start of the turn and ends it. */
  bust?: boolean;
  /** Player index that won the match with this dart. */
  winner?: number;
  /** Ends the match now, ranked by standing (allows draws). */
  finish?: boolean;
  endTurn?: boolean;
  /** Short message worth announcing. */
  note?: string;
}

export interface PlayerView {
  main: string;
  sub?: string;
  /** Per-target marks (0-3), for cricket-style scoreboards. */
  marks?: number[];
  out?: boolean;
}

export interface GameDef<D = unknown> {
  id: string;
  name: string;
  tagline: string;
  rules: string[];
  group: "Classic" | "Party" | "Practice";
  accent: string;
  min: number;
  max: number;
  options: OptionSpec[];
  init(config: MatchConfig): D;
  dart(data: D, ctx: Context, seg: Segment): DartResult;
  /** Runs once when a turn finishes without a bust or a win. */
  endTurn?(data: D, ctx: Context): DartResult | void;
  /** 0 means unlimited. */
  maxRounds(options: Options, players: number): number;
  /** Ranking value used when the round limit ends the match; highest wins. */
  standing(data: D, player: number, options: Options): number;
  view(data: D, player: number, ctx: Context): PlayerView;
  /** Column headings for marks-based games. */
  targets?: number[];
  /** Segments to highlight for the current thrower. */
  highlight?(data: D, ctx: Context): SegmentId[];
  /** Where a computer player should throw. */
  aim(data: D, ctx: Context): SegmentId;
  isOut?(data: D, player: number): boolean;
  /** One line of help for the current thrower, such as a checkout route. */
  hint?(data: D, ctx: Context): string | undefined;
}
