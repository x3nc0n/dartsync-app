/**
 * Segment IDs follow the Granboard layout: four per number (inner single, triple,
 * outer single, double), then bull, double bull, miss, bust and the board button.
 */
export type SegmentId = number;

export const BULL: SegmentId = 80;
export const DBL_BULL: SegmentId = 81;
export const MISS: SegmentId = 82;
export const BUTTON: SegmentId = 84;

export interface Segment {
  id: SegmentId;
  /** 1-20, 25 for the bull, 0 for a miss */
  num: number;
  /** 1 single, 2 double, 3 triple, 0 miss */
  mult: 0 | 1 | 2 | 3;
  value: number;
  name: string;
}

function build(id: SegmentId): Segment {
  if (id >= 0 && id < 80) {
    const num = Math.floor(id / 4) + 1;
    const mult = id % 4 === 1 ? 3 : id % 4 === 3 ? 2 : 1;
    const prefix = mult === 3 ? "T" : mult === 2 ? "D" : "";
    return { id, num, mult, value: num * mult, name: `${prefix}${num}` };
  }
  if (id === BULL) return { id, num: 25, mult: 1, value: 25, name: "BULL" };
  if (id === DBL_BULL) return { id, num: 25, mult: 2, value: 50, name: "D-BULL" };
  return { id: MISS, num: 0, mult: 0, value: 0, name: "MISS" };
}

const SEGMENTS = Array.from({ length: 83 }, (_, i) => build(i));

export const segment = (id: SegmentId): Segment => SEGMENTS[id] ?? SEGMENTS[MISS];

export const single = (n: number) => (n === 25 ? BULL : (n - 1) * 4 + 2);
export const innerSingle = (n: number) => (n === 25 ? BULL : (n - 1) * 4);
export const triple = (n: number) => (n === 25 ? DBL_BULL : (n - 1) * 4 + 1);
export const double = (n: number) => (n === 25 ? DBL_BULL : (n - 1) * 4 + 3);

/** Every segment belonging to a number, used for board highlighting. */
export const allOf = (n: number): SegmentId[] =>
  n === 25 ? [BULL, DBL_BULL] : [0, 1, 2, 3].map((k) => (n - 1) * 4 + k);
