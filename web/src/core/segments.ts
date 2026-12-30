/** A segment ID is its ring's base plus its number, so D16 is 216. */
export type SegmentId = number;

const OUTER = 100;
const DOUBLE = 200;
const TRIPLE = 300;
const INNER = 400;

export const BULL: SegmentId = OUTER + 25;
export const DBL_BULL: SegmentId = DOUBLE + 25;
export const MISS: SegmentId = 900;
export const BUTTON: SegmentId = 901;

export interface Segment {
  id: SegmentId;
  /** 1-20, 25 for the bull, 0 for a miss */
  num: number;
  /** 1 single, 2 double, 3 triple, 0 miss */
  mult: 0 | 1 | 2 | 3;
  value: number;
  name: string;
}

export const single = (n: number) => OUTER + n;
export const innerSingle = (n: number) => (n === 25 ? BULL : INNER + n);
export const triple = (n: number) => (n === 25 ? DBL_BULL : TRIPLE + n);
export const double = (n: number) => DOUBLE + n;

/** Every segment belonging to a number, used for board highlighting. */
export const allOf = (n: number): SegmentId[] =>
  n === 25 ? [BULL, DBL_BULL] : [innerSingle(n), triple(n), single(n), double(n)];

const entry = (id: SegmentId, num: number, mult: Segment["mult"], name: string): [SegmentId, Segment] => [
  id,
  { id, num, mult, value: num * mult, name },
];

const NONE: Segment = entry(MISS, 0, 0, "MISS")[1];

const SEGMENTS = new Map<SegmentId, Segment>([
  ...Array.from({ length: 20 }, (_, i) => i + 1).flatMap((n) => [
    entry(innerSingle(n), n, 1, `${n}`),
    entry(single(n), n, 1, `${n}`),
    entry(double(n), n, 2, `D${n}`),
    entry(triple(n), n, 3, `T${n}`),
  ]),
  entry(BULL, 25, 1, "BULL"),
  entry(DBL_BULL, 25, 2, "D-BULL"),
  [MISS, NONE],
]);

export const segment = (id: SegmentId): Segment => SEGMENTS.get(id) ?? NONE;

/** Data saved before the current numbering used 0-84. Other values are returned unchanged. */
export function upgradeSegment(id: number): number {
  if (id < 0 || id > 84) return id;
  if (id < 80) return [innerSingle, triple, single, double][id % 4](Math.floor(id / 4) + 1);
  return id === 80 ? BULL : id === 81 ? DBL_BULL : id === 84 ? BUTTON : MISS;
}

export function upgradeHits(hits: Record<number, number>): Record<number, number> {
  const result: Record<number, number> = {};
  for (const [key, n] of Object.entries(hits)) {
    const id = upgradeSegment(Number(key));
    result[id] = (result[id] ?? 0) + n;
  }
  return result;
}
