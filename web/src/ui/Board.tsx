import { ORDER, TOUCH, centreOf } from "../core/geometry";
import { BULL, DBL_BULL, MISS, double, innerSingle, segment, single, triple, type SegmentId } from "../core/segments";

const point = (radius: number, angle: number) => `${(Math.sin(angle) * radius).toFixed(4)} ${(-Math.cos(angle) * radius).toFixed(4)}`;

/** An annular wedge; angles are clockwise from 12 o'clock. */
function wedge(inner: number, outer: number, from: number, to: number) {
  return `M${point(outer, from)}A${outer} ${outer} 0 0 1 ${point(outer, to)}L${point(inner, to)}A${inner} ${inner} 0 0 0 ${point(inner, from)}Z`;
}

const R = TOUCH;
const SEGMENT_PATHS = ORDER.flatMap((num, i) => {
  const from = ((i - 0.5) * Math.PI) / 10;
  const to = ((i + 0.5) * Math.PI) / 10;
  const tone = i % 2;
  return [
    { id: innerSingle(num), d: wedge(R.bull, R.tripleIn, from, to), fill: `single${tone}` },
    { id: triple(num), d: wedge(R.tripleIn, R.tripleOut, from, to), fill: `ring${tone}` },
    { id: single(num), d: wedge(R.tripleOut, R.doubleIn, from, to), fill: `single${tone}` },
    { id: double(num), d: wedge(R.doubleIn, R.doubleOut, from, to), fill: `ring${tone}` },
  ];
});

interface Props {
  onHit?: (id: SegmentId) => void;
  highlight?: SegmentId[];
  /** Most recent dart; change `flashKey` to replay the animation. */
  flash?: SegmentId;
  flashKey?: number;
  /** Markers for the darts of the current turn. */
  darts?: SegmentId[];
  /** Hit counts per segment, drawn as a heatmap. */
  heat?: Record<number, number>;
}

export function Board({ onHit, highlight = [], flash, flashKey, darts = [], heat }: Props) {
  const glow = new Set(highlight);
  const max = heat ? Math.max(1, ...Object.entries(heat).map(([id, n]) => (Number(id) === MISS ? 0 : n))) : 1;
  const heatOf = (id: SegmentId) => (heat?.[id] ? 0.25 + 0.75 * Math.sqrt(heat[id] / max) : 0);

  const handle = (event: Event) => {
    const id = (event.target as Element).getAttribute("data-seg");
    if (id !== null) onHit?.(Number(id));
  };

  const shape = (id: SegmentId, fill: string, props: { d?: string; r?: number }) => {
    const common = { "data-seg": id, class: `seg ${heat ? "cold" : fill}`, "aria-label": segment(id).name };
    return (
      <g key={id}>
        {props.d ? <path {...common} d={props.d} /> : <circle {...common} r={props.r} />}
        {heat ? (
          props.d ? <path class="heat" d={props.d} opacity={heatOf(id)} /> : <circle class="heat" r={props.r} opacity={heatOf(id)} />
        ) : null}
        {glow.has(id) && (props.d ? <path class="glow" d={props.d} /> : <circle class="glow" r={props.r} />)}
        {flash === id && (props.d ? <path key={flashKey} class="flash" d={props.d} /> : <circle key={flashKey} class="flash" r={props.r} />)}
      </g>
    );
  };

  return (
    <svg class={`board ${onHit ? "tappable" : ""}`} viewBox="-1.23 -1.23 2.46 2.46" onClick={handle} role="group" aria-label="Dartboard">
      <circle class="surround" r="1.22" data-seg={onHit ? MISS : undefined} aria-label="MISS" />
      <circle class="wire" r="1.01" />
      {SEGMENT_PATHS.map((s) => shape(s.id, s.fill, { d: s.d }))}
      {shape(BULL, "ring1", { r: R.bull })}
      {shape(DBL_BULL, "ring0", { r: R.dblBull })}
      {ORDER.map((num, i) => (
        <text key={num} class="number" x={Math.sin((i * Math.PI) / 10) * 1.11} y={-Math.cos((i * Math.PI) / 10) * 1.11}>
          {num}
        </text>
      ))}
      {darts.map((id, i) => {
        if (id === MISS) return null;
        const [x, y] = centreOf(id, R);
        return (
          <g key={i} class="marker" transform={`translate(${x + (i - 1) * 0.035} ${y + (i - 1) * 0.02})`}>
            <circle r="0.045" />
            <text>{i + 1}</text>
          </g>
        );
      })}
    </svg>
  );
}
