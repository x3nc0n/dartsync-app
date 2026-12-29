import { BULL, DBL_BULL, double, segment, single, triple, type Segment, type SegmentId } from "../segments";
import type { Context, GameDef, Options } from "../types";

export type OutRule = "straight" | "double" | "master";

const canFinish = (seg: Segment, out: OutRule) =>
  out === "straight" || seg.mult === 2 || (out === "master" && seg.mult === 3);

const NUMBERS = Array.from({ length: 20 }, (_, i) => 20 - i);
const SETUP: SegmentId[] = [...NUMBERS.map(triple), ...NUMBERS.map(single), BULL, DBL_BULL, ...NUMBERS.map(double)];
const FAVOURITE_DOUBLES = [20, 16, 18, 12, 10, 8, 4, 2, 6, 14, 19, 17, 15, 13, 11, 9, 7, 5, 3, 1].map(double);
const FINISHERS: Record<OutRule, SegmentId[]> = {
  double: [...FAVOURITE_DOUBLES, DBL_BULL],
  master: [...FAVOURITE_DOUBLES, DBL_BULL, ...NUMBERS.map(triple)],
  straight: [...NUMBERS.map(single), BULL, ...FAVOURITE_DOUBLES, DBL_BULL, ...NUMBERS.map(triple)],
};

/** Shortest way to finish `remaining` with at most `darts` darts. */
export function checkout(remaining: number, darts: number, out: OutRule): SegmentId[] | undefined {
  if (remaining < 1 || remaining > darts * 60 || darts < 1) return;
  for (let length = 1; length <= darts; length++) {
    const route = search(remaining, length, FINISHERS[out]);
    if (route) return route;
  }
}

function search(remaining: number, length: number, finishers: SegmentId[]): SegmentId[] | undefined {
  for (const last of finishers) {
    const left = remaining - segment(last).value;
    if (length === 1) {
      if (left === 0) return [last];
      continue;
    }
    if (left < 1 || left > (length - 1) * 60) continue;
    const before = search(left, length - 1, SETUP);
    if (before) return [...before, last];
  }
}

interface X01Data {
  score: number[];
  open: boolean[];
}

const outRule = (o: Options) => o.out as OutRule;

const route = (data: X01Data, ctx: Context) =>
  data.open[ctx.player] ? checkout(data.score[ctx.player], 3 - ctx.dart, outRule(ctx.config.options)) : undefined;

export const x01: GameDef<X01Data> = {
  id: "x01",
  name: "01",
  tagline: "Race from 301, 501 or 701 down to zero",
  rules: [
    "Each dart is subtracted from your score.",
    "First to reach exactly zero wins.",
    "Going below zero (or leaving 1 when you must finish on a double or triple) is a bust: your score returns to where the turn began.",
  ],
  group: "Classic",
  accent: "#ff5a5f",
  min: 1,
  max: 8,
  options: [
    { key: "start", label: "Start score", default: 501, choices: [301, 501, 701].map((v) => ({ value: v, label: String(v) })) },
    { key: "in", label: "Start on", default: "straight", choices: [{ value: "straight", label: "Any" }, { value: "double", label: "Double in" }] },
    { key: "out", label: "Finish on", default: "straight", choices: [{ value: "straight", label: "Any" }, { value: "double", label: "Double out" }, { value: "master", label: "Master out" }] },
    { key: "rounds", label: "Round limit", default: 20, choices: [{ value: 10, label: "10" }, { value: 15, label: "15" }, { value: 20, label: "20" }, { value: 0, label: "None" }] },
  ],
  init: ({ players, options }) => ({
    score: players.map(() => Number(options.start)),
    open: players.map(() => options.in !== "double"),
  }),
  dart(data, ctx, seg) {
    const p = ctx.player;
    if (!data.open[p]) {
      if (seg.mult !== 2) return { note: "Double in" };
      data.open[p] = true;
    }
    const out = outRule(ctx.config.options);
    const left = data.score[p] - seg.value;
    if (left < 0 || (left === 0 && !canFinish(seg, out)) || (left === 1 && out !== "straight")) {
      const why = left < 0 ? "BUST" : left === 1 ? "Can't leave 1" : out === "master" ? "Finish on a double or triple" : "Finish on a double";
      return { bust: true, note: why };
    }
    data.score[p] = left;
    return left === 0 ? { score: seg.value, winner: p } : { score: seg.value };
  },
  maxRounds: (o) => Number(o.rounds),
  standing: (data, p) => -data.score[p],
  view: (data, p) => ({ main: String(data.score[p]) }),
  hint(data, ctx) {
    if (!data.open[ctx.player]) return "Hit any double to start scoring";
    return route(data, ctx)?.map((id) => segment(id).name).join("  ");
  },
  highlight(data, ctx) {
    const next = route(data, ctx)?.[0];
    return next === undefined ? [] : [next];
  },
  aim(data, ctx) {
    if (!data.open[ctx.player]) return double(20);
    const next = route(data, ctx)?.[0];
    if (next !== undefined) return next;
    const left = data.score[ctx.player];
    if (left > 61) return triple(20);
    // Set up a comfortable double for later.
    const setup = [32, 40, 16, 8, 4, 2].find((leave) => left - leave >= 1 && left - leave <= 20);
    return single(setup === undefined ? 1 : left - setup);
  },
};
