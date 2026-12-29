import { DBL_BULL, allOf, double, segment, single, triple } from "../segments";
import type { GameDef } from "../types";

const totals = (players: unknown[]) => players.map(() => 0);

export const countUp: GameDef<{ total: number[] }> = {
  id: "countup",
  name: "Count Up",
  tagline: "Eight rounds, highest total wins",
  rules: ["Every dart adds its value to your total.", "The highest total after the final round wins."],
  group: "Party",
  accent: "#ffb703",
  min: 1,
  max: 8,
  options: [{ key: "rounds", label: "Rounds", default: 8, choices: [5, 8, 10].map((v) => ({ value: v, label: String(v) })) }],
  init: ({ players }) => ({ total: totals(players) }),
  dart(data, ctx, seg) {
    data.total[ctx.player] += seg.value;
    return { score: seg.value };
  },
  maxRounds: (o) => Number(o.rounds),
  standing: (data, p) => data.total[p],
  view: (data, p) => ({ main: String(data.total[p]) }),
  aim: () => triple(20),
};

export const gotcha: GameDef<{ total: number[] }> = {
  id: "gotcha",
  name: "Gotcha",
  tagline: "Hit the target exactly; land on a rival to reset them",
  rules: [
    "Add up your darts to reach the target score exactly.",
    "Going over the target is a bust.",
    "Matching an opponent's score exactly knocks them back to zero.",
  ],
  group: "Party",
  accent: "#f15bb5",
  min: 2,
  max: 8,
  options: [{ key: "target", label: "Target", default: 301, choices: [201, 301, 501].map((v) => ({ value: v, label: String(v) })) }],
  init: ({ players }) => ({ total: totals(players) }),
  dart(data, ctx, seg) {
    const p = ctx.player;
    const target = Number(ctx.config.options.target);
    const next = data.total[p] + seg.value;
    if (next > target) return { bust: true, note: "BUST" };
    data.total[p] = next;
    if (next === target) return { score: seg.value, winner: p };
    let note: string | undefined;
    data.total.forEach((t, i) => {
      if (i !== p && seg.value > 0 && t === next) {
        data.total[i] = 0;
        note = "GOTCHA!";
      }
    });
    return { score: seg.value, note };
  },
  maxRounds: () => 25,
  standing: (data, p) => data.total[p],
  view: (data, p, ctx) => ({ main: String(data.total[p]), sub: `${Number(ctx.config.options.target) - data.total[p]} to go` }),
  aim(data, ctx) {
    const need = Number(ctx.config.options.target) - data.total[ctx.player];
    if (need > 60) return triple(20);
    if (need <= 20) return single(need);
    if (need % 3 === 0) return triple(need / 3);
    if (need % 2 === 0 && need <= 40) return double(need / 2);
    return single(Math.min(20, need - 20));
  },
};

interface KillerData {
  number: number[];
  lives: number[];
  killer: boolean[];
}

const rivals = (data: KillerData, p: number) => data.lives.flatMap((l, i) => (i !== p && l > 0 ? [i] : []));

export const killer: GameDef<KillerData> = {
  id: "killer",
  name: "Killer",
  tagline: "Become a killer, then take everyone's lives",
  rules: [
    "Everyone gets a random number.",
    "Hit the double of your number (or any part, depending on options) to become a killer.",
    "Killers remove lives by hitting a rival's number: double = 2, triple = 3. Hit your own and you lose lives too.",
    "Last player alive wins.",
  ],
  group: "Party",
  accent: "#9b5de5",
  min: 2,
  max: 8,
  options: [
    { key: "lives", label: "Lives", default: 3, choices: [3, 5, 7].map((v) => ({ value: v, label: String(v) })) },
    { key: "arm", label: "Become killer on", default: "double", choices: [{ value: "double", label: "Double" }, { value: "any", label: "Any hit" }] },
  ],
  init({ players, options, seed }) {
    const pool = Array.from({ length: 20 }, (_, i) => i + 1);
    let state = seed >>> 0;
    const number = players.map(() => {
      state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
      return pool.splice((state >>> 8) % pool.length, 1)[0];
    });
    return { number, lives: players.map(() => Number(options.lives)), killer: players.map(() => false) };
  },
  dart(data, ctx, seg) {
    const p = ctx.player;
    if (!data.killer[p]) {
      if (seg.num === data.number[p] && (ctx.config.options.arm === "any" || seg.mult === 2)) {
        data.killer[p] = true;
        return { note: "KILLER!" };
      }
      return {};
    }
    const victim = data.number.indexOf(seg.num);
    if (victim < 0 || data.lives[victim] <= 0) return {};
    const taken = Math.min(seg.mult, data.lives[victim]);
    data.lives[victim] -= taken;
    const alive = data.lives.flatMap((l, i) => (l > 0 ? [i] : []));
    const note = data.lives[victim] === 0 ? "ELIMINATED" : `-${taken} LIFE`;
    if (alive.length === 1) return { marks: taken, winner: alive[0], note };
    return { marks: taken, note, endTurn: data.lives[p] === 0 };
  },
  maxRounds: () => 30,
  standing: (data, p) => data.lives[p] + (data.killer[p] ? 0.5 : 0),
  isOut: (data, p) => data.lives[p] <= 0,
  view: (data, p) => ({
    main: data.lives[p] > 0 ? "♥".repeat(data.lives[p]) : "OUT",
    sub: `#${data.number[p]}${data.killer[p] ? " · KILLER" : ""}`,
    out: data.lives[p] <= 0,
  }),
  highlight(data, ctx) {
    const p = ctx.player;
    if (!data.killer[p]) {
      return ctx.config.options.arm === "any" ? allOf(data.number[p]) : [double(data.number[p])];
    }
    return rivals(data, p).flatMap((i) => allOf(data.number[i]));
  },
  aim(data, ctx) {
    const p = ctx.player;
    if (!data.killer[p]) return ctx.config.options.arm === "any" ? single(data.number[p]) : double(data.number[p]);
    const [victim] = rivals(data, p).sort((a, b) => data.lives[b] - data.lives[a]);
    return triple(data.number[victim]);
  },
};

export const shanghai: GameDef<{ total: number[]; mults: number }> = {
  id: "shanghai",
  name: "Shanghai",
  tagline: "One number per round; S+D+T wins outright",
  rules: [
    "Round 1 targets the 1, round 2 the 2, and so on. Only the round's number scores.",
    "Hit a single, double and triple of it in one turn (a Shanghai) to win immediately.",
    "Otherwise the highest total wins.",
  ],
  group: "Party",
  accent: "#00bbf9",
  min: 1,
  max: 8,
  options: [{ key: "rounds", label: "Rounds", default: 7, choices: [7, 10, 20].map((v) => ({ value: v, label: String(v) })) }],
  init: ({ players }) => ({ total: totals(players), mults: 0 }),
  dart(data, ctx, seg) {
    if (ctx.dart === 0) data.mults = 0;
    if (seg.num !== ctx.round) return {};
    data.total[ctx.player] += seg.value;
    data.mults |= 1 << seg.mult;
    if (data.mults === 0b1110) return { score: seg.value, winner: ctx.player, note: "SHANGHAI!" };
    return { score: seg.value };
  },
  maxRounds: (o) => Number(o.rounds),
  standing: (data, p) => data.total[p],
  view: (data, p) => ({ main: String(data.total[p]) }),
  hint: (_, ctx) => `Target ${ctx.round}`,
  highlight: (_, ctx) => allOf(ctx.round),
  aim: (_, ctx) => triple(ctx.round),
};

export const baseball: GameDef<{ runs: number[] }> = {
  id: "baseball",
  name: "Baseball",
  tagline: "Nine innings, most runs wins",
  rules: ["Inning N targets number N.", "Single = 1 run, double = 2, triple = 3.", "Most runs after nine innings wins."],
  group: "Party",
  accent: "#80ed99",
  min: 1,
  max: 8,
  options: [],
  init: ({ players }) => ({ runs: totals(players) }),
  dart(data, ctx, seg) {
    if (seg.num !== ctx.round) return {};
    data.runs[ctx.player] += seg.mult;
    return { score: seg.mult, marks: seg.mult };
  },
  maxRounds: () => 9,
  standing: (data, p) => data.runs[p],
  view: (data, p) => ({ main: String(data.runs[p]), sub: "runs" }),
  hint: (_, ctx) => `Inning ${ctx.round}: hit ${ctx.round}`,
  highlight: (_, ctx) => allOf(ctx.round),
  aim: (_, ctx) => triple(ctx.round),
};

type HalveTarget = number | "double" | "triple";
const HALVE: HalveTarget[] = [15, 16, "double", 17, 18, "triple", 19, 20, 25];
const halveLabel = (t: HalveTarget) => (t === 25 ? "Bull" : t === "double" ? "Any double" : t === "triple" ? "Any triple" : String(t));
const halveTarget = (round: number) => HALVE[Math.min(round, HALVE.length) - 1];
const halveSegments = (t: HalveTarget) =>
  typeof t === "number"
    ? allOf(t)
    : Array.from({ length: 20 }, (_, i) => (t === "double" ? double : triple)(i + 1));

export const halveIt: GameDef<{ total: number[]; hit: boolean }> = {
  id: "halveit",
  name: "Halve It",
  tagline: "Miss the target and your score is halved",
  rules: [
    "Targets in order: 15, 16, any double, 17, 18, any triple, 19, 20, bull.",
    "Hits add their value. Miss with all three darts and your score is halved.",
    "Highest score after the bull round wins.",
  ],
  group: "Party",
  accent: "#fb5607",
  min: 1,
  max: 8,
  options: [],
  init: ({ players }) => ({ total: players.map(() => 40), hit: false }),
  dart(data, ctx, seg) {
    const t = halveTarget(ctx.round);
    const hit = t === "double" ? seg.mult === 2 : t === "triple" ? seg.mult === 3 : seg.num === t;
    if (!hit) return {};
    data.hit = true;
    data.total[ctx.player] += seg.value;
    return { score: seg.value };
  },
  endTurn(data, ctx) {
    const halve = !data.hit;
    data.hit = false;
    if (!halve) return;
    data.total[ctx.player] = Math.ceil(data.total[ctx.player] / 2);
    return { note: "HALVED" };
  },
  maxRounds: () => HALVE.length,
  standing: (data, p) => data.total[p],
  view: (data, p) => ({ main: String(data.total[p]) }),
  hint: (_, ctx) => `Target: ${halveLabel(halveTarget(ctx.round))}`,
  highlight: (_, ctx) => halveSegments(halveTarget(ctx.round)),
  aim(_, ctx) {
    const t = halveTarget(ctx.round);
    return t === "double" ? double(16) : t === "triple" ? triple(20) : t === 25 ? DBL_BULL : triple(t);
  },
};

/** 1-20 then the bull (25). */
const clockNumber = (position: number) => (position >= 20 ? 25 : position + 1);

export const clock: GameDef<{ position: number[] }> = {
  id: "clock",
  name: "Round the Clock",
  tagline: "Hit 1 to 20 in order, then the bull",
  rules: ["Hit 1, then 2, and so on up to 20, then the bull.", "With skips on, doubles move you 2 places and triples 3 (never past 20)."],
  group: "Practice",
  accent: "#4cc9f0",
  min: 1,
  max: 8,
  options: [{ key: "skip", label: "Double/triple skips", default: "off", choices: [{ value: "off", label: "Off" }, { value: "on", label: "On" }] }],
  init: ({ players }) => ({ position: totals(players) }),
  dart(data, ctx, seg) {
    const p = ctx.player;
    const at = data.position[p];
    if (seg.num !== clockNumber(at)) return {};
    if (at >= 20) {
      data.position[p] = 21;
      return { marks: 1, winner: p };
    }
    data.position[p] = Math.min(20, at + (ctx.config.options.skip === "on" ? seg.mult : 1));
    return { marks: 1 };
  },
  maxRounds: () => 0,
  standing: (data, p) => data.position[p],
  view(data, p) {
    const target = clockNumber(data.position[p]);
    return { main: target === 25 ? "Bull" : String(target), sub: `${data.position[p]}/21` };
  },
  highlight: (data, ctx) => allOf(clockNumber(data.position[ctx.player])),
  aim(data, ctx) {
    const n = clockNumber(data.position[ctx.player]);
    return n === 25 ? DBL_BULL : ctx.config.options.skip === "on" ? triple(n) : single(n);
  },
};

const bobTarget = (round: number) => double(round > 20 ? 25 : round);

export const bobs27: GameDef<{ total: number[]; hit: boolean }> = {
  id: "bobs27",
  name: "Bob's 27",
  tagline: "The classic doubles practice drill",
  rules: [
    "Start on 27. Each round targets the next double, D1 to D20 then double bull.",
    "Each hit adds the double's value; a turn with no hits subtracts it.",
    "Drop to zero or below and you're out. Highest score wins.",
  ],
  group: "Practice",
  accent: "#c77dff",
  min: 1,
  max: 8,
  options: [],
  init: ({ players }) => ({ total: players.map(() => 27), hit: false }),
  dart(data, ctx, seg) {
    if (seg.id !== bobTarget(ctx.round)) return {};
    data.hit = true;
    data.total[ctx.player] += seg.value;
    return { score: seg.value, marks: 1 };
  },
  endTurn(data, ctx) {
    const missed = !data.hit;
    data.hit = false;
    if (!missed) return;
    data.total[ctx.player] -= segment(bobTarget(ctx.round)).value;
    if (data.total.every((t) => t <= 0)) return { finish: true };
    if (data.total[ctx.player] <= 0) return { note: "OUT" };
  },
  maxRounds: () => 21,
  standing: (data, p) => data.total[p],
  isOut: (data, p) => data.total[p] <= 0,
  view: (data, p) => ({ main: String(data.total[p]), out: data.total[p] <= 0 }),
  hint: (_, ctx) => `Hit ${segment(bobTarget(ctx.round)).name}`,
  highlight: (_, ctx) => [bobTarget(ctx.round)],
  aim: (_, ctx) => bobTarget(ctx.round),
};
