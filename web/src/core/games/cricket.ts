import { DBL_BULL, allOf, triple } from "../segments";
import type { Context, GameDef } from "../types";

export const CRICKET_NUMBERS = [20, 19, 18, 17, 16, 15, 25];

interface CricketData {
  marks: number[][];
  points: number[];
}

type Mode = "standard" | "cutthroat" | "noscore";

const closedAll = (data: CricketData, p: number) => data.marks[p].every((m) => m >= 3);

/** Higher is better in every mode. */
function rank(data: CricketData, p: number, mode: Mode) {
  const marks = data.marks[p].reduce((a, b) => a + b, 0);
  if (mode === "noscore") return marks;
  return (mode === "cutthroat" ? -data.points[p] : data.points[p]) + marks / 1000;
}

function winnerOf(data: CricketData, current: number, mode: Mode): number | undefined {
  const order = [current, ...data.points.map((_, i) => i).filter((i) => i !== current)];
  return order.find((p) => {
    if (!closedAll(data, p)) return false;
    if (mode === "noscore") return true;
    return data.points.every((other) => (mode === "cutthroat" ? data.points[p] <= other : data.points[p] >= other));
  });
}

const openNumbers = (data: CricketData, ctx: Context) => {
  const mine = data.marks[ctx.player];
  const unclosed = CRICKET_NUMBERS.filter((_, i) => mine[i] < 3);
  if (ctx.config.options.mode === "noscore") return unclosed;
  const scoring = CRICKET_NUMBERS.filter((_, i) => mine[i] >= 3 && data.marks.some((m) => m[i] < 3));
  return [...unclosed, ...scoring];
};

export const cricket: GameDef<CricketData> = {
  id: "cricket",
  name: "Cricket",
  tagline: "Close 15-20 and bull before your rivals",
  rules: [
    "Hit 15-20 and the bull three times each to close them (double = 2, triple = 3).",
    "Standard: extra hits on your closed numbers score for you while any opponent is still open. Close everything with the most points.",
    "Cut throat: extra hits give points to opponents who are still open. Fewest points wins.",
    "No score: first to close everything wins.",
  ],
  group: "Classic",
  accent: "#2ec4b6",
  min: 1,
  max: 8,
  options: [
    { key: "mode", label: "Scoring", default: "standard", choices: [{ value: "standard", label: "Standard" }, { value: "cutthroat", label: "Cut throat" }, { value: "noscore", label: "No score" }] },
    { key: "rounds", label: "Round limit", default: 20, choices: [{ value: 15, label: "15" }, { value: 20, label: "20" }, { value: 25, label: "25" }, { value: 0, label: "None" }] },
  ],
  targets: CRICKET_NUMBERS,
  init: ({ players }) => ({
    marks: players.map(() => CRICKET_NUMBERS.map(() => 0)),
    points: players.map(() => 0),
  }),
  dart(data, ctx, seg) {
    const index = CRICKET_NUMBERS.indexOf(seg.num);
    if (index < 0) return {};
    const p = ctx.player;
    const mode = ctx.config.options.mode as Mode;
    const closing = Math.min(3 - data.marks[p][index], seg.mult);
    data.marks[p][index] += closing;

    let extra = seg.mult - closing;
    let score = 0;
    const open = data.marks.flatMap((m, i) => (i !== p && m[index] < 3 ? [i] : []));
    if (extra > 0 && mode !== "noscore" && open.length) {
      score = extra * seg.num;
      if (mode === "standard") data.points[p] += score;
      else open.forEach((i) => (data.points[i] += score));
    } else {
      extra = 0;
    }

    const marks = closing + extra;
    const note = closing > 0 && data.marks[p][index] === 3 ? "CLOSED" : undefined;
    const winner = winnerOf(data, p, mode);
    if (winner !== undefined) return { marks, score, winner };
    // Nobody can score any more, so the points decide.
    if (data.marks.every((m) => m.every((v) => v >= 3))) return { marks, score, finish: true };
    return { marks, score, note };
  },
  maxRounds: (o) => Number(o.rounds),
  standing: (data, p, options) => rank(data, p, options.mode as Mode),
  view: (data, p, ctx) => ({
    main: ctx.config.options.mode === "noscore" ? `${data.marks[p].reduce((a, b) => a + b, 0)}/21` : String(data.points[p]),
    marks: data.marks[p],
  }),
  highlight: (data, ctx) => openNumbers(data, ctx).flatMap(allOf),
  aim(data, ctx) {
    const [next = 20] = openNumbers(data, ctx);
    return next === 25 ? DBL_BULL : triple(next);
  },
};
