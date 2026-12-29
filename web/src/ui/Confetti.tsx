import { useEffect, useRef } from "preact/hooks";

/** A short, self-cleaning burst; the canvas is only alive while pieces are falling. */
export function Confetti({ colors }: { colors: string[] }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const canvas = ref.current!;
    const g = canvas.getContext("2d");
    if (!g || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    canvas.width = innerWidth;
    canvas.height = innerHeight;
    const pieces = Array.from({ length: 110 }, (_, i) => ({
      x: Math.random() * canvas.width,
      y: -Math.random() * canvas.height * 0.6,
      vx: (Math.random() - 0.5) * 2,
      vy: 2 + Math.random() * 3,
      a: Math.random() * Math.PI,
      c: colors[i % colors.length],
    }));
    let frame = 0;
    let ticks = 0;
    const draw = () => {
      g.clearRect(0, 0, canvas.width, canvas.height);
      for (const p of pieces) {
        p.x += p.vx;
        p.y += p.vy;
        p.a += 0.1;
        g.fillStyle = p.c;
        g.fillRect(p.x, p.y, 9, 5 + Math.sin(p.a) * 5);
      }
      if (++ticks < 260) frame = requestAnimationFrame(draw);
      else g.clearRect(0, 0, canvas.width, canvas.height);
    };
    draw();
    return () => cancelAnimationFrame(frame);
  }, []);
  return <canvas ref={ref} class="confetti" aria-hidden="true" />;
}
