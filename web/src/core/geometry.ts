import { BULL, DBL_BULL, MISS, double, innerSingle, segment, single, triple, type SegmentId } from "./segments";

/** Numbers clockwise from the top of the board. */
export const ORDER = [20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5];

export interface Rings {
  dblBull: number;
  bull: number;
  tripleIn: number;
  tripleOut: number;
  doubleIn: number;
  doubleOut: number;
}

/** Real soft-tip proportions, used by the computer player. */
export const REAL: Rings = { dblBull: 0.037, bull: 0.094, tripleIn: 0.582, tripleOut: 0.629, doubleIn: 0.953, doubleOut: 1 };

/** Widened rings so every segment is a usable touch target on an 8" screen. */
export const TOUCH: Rings = { dblBull: 0.085, bull: 0.19, tripleIn: 0.52, tripleOut: 0.67, doubleIn: 0.85, doubleOut: 1 };

/** Angle in radians, clockwise from 12 o'clock, of the middle of a number's wedge. */
const angleOf = (num: number) => (ORDER.indexOf(num) * Math.PI) / 10;

export function segmentAt(x: number, y: number, r: Rings = REAL): SegmentId {
  const radius = Math.hypot(x, y);
  if (radius <= r.dblBull) return DBL_BULL;
  if (radius <= r.bull) return BULL;
  if (radius > r.doubleOut) return MISS;
  const turn = (Math.atan2(x, -y) / (Math.PI * 2) + 1 + 1 / 40) % 1;
  const num = ORDER[Math.floor(turn * 20)];
  if (radius >= r.doubleIn) return double(num);
  if (radius > r.tripleOut) return single(num);
  if (radius >= r.tripleIn) return triple(num);
  return innerSingle(num);
}

/** Centre point of a segment, the place a player would aim for. */
export function centreOf(id: SegmentId, r: Rings = REAL): [number, number] {
  const seg = segment(id);
  if (seg.num === 25 || seg.mult === 0) return [0, 0];
  const radius =
    seg.mult === 3
      ? (r.tripleIn + r.tripleOut) / 2
      : seg.mult === 2
        ? (r.doubleIn + r.doubleOut) / 2
        : id === innerSingle(seg.num)
          ? (r.bull + r.tripleIn) / 2
          : (r.tripleOut + r.doubleIn) / 2;
  const a = angleOf(seg.num);
  return [Math.sin(a) * radius, -Math.cos(a) * radius];
}

export const BOT_SPREAD = [0.2, 0.1, 0.045];

/** Simulate a computer throw with a normally distributed scatter around the aim point. */
export function botThrow(aim: SegmentId, level: number, random: () => number = Math.random): SegmentId {
  const [x, y] = centreOf(aim);
  const sigma = BOT_SPREAD[Math.min(Math.max(level, 1), BOT_SPREAD.length) - 1];
  const magnitude = sigma * Math.sqrt(-2 * Math.log(1 - random()));
  const theta = 2 * Math.PI * random();
  return segmentAt(x + magnitude * Math.cos(theta), y + magnitude * Math.sin(theta));
}
