const ICONS: Record<string, preact.JSX.Element> = {
  x01: (
    <text x="24" y="31" class="glyph">
      501
    </text>
  ),
  cricket: (
    <>
      <circle cx="24" cy="24" r="15" />
      <path d="M14 14l20 20M34 14L14 34" />
    </>
  ),
  countup: <path d="M8 40h32M12 40V28h6v12M21 40V20h6v20M30 40V10h6v30" />,
  gotcha: (
    <>
      <circle cx="24" cy="24" r="14" />
      <circle cx="24" cy="24" r="4" />
      <path d="M24 4v10M24 34v10M4 24h10M34 24h10" />
    </>
  ),
  killer: (
    <>
      <path d="M10 22c0-9 6-15 14-15s14 6 14 15c0 5-2 8-5 9v7H15v-7c-3-1-5-4-5-9z" />
      <circle cx="18" cy="23" r="3.5" />
      <circle cx="30" cy="23" r="3.5" />
      <path d="M21 38v-5M27 38v-5" />
    </>
  ),
  shanghai: <path d="M6 18L24 6l18 12H6zM10 30l14-10 14 10H10zM16 42V30h16v12M8 42h32" />,
  baseball: (
    <>
      <circle cx="24" cy="24" r="17" />
      <path d="M13 11c6 6 6 20 0 26M35 11c-6 6-6 20 0 26" />
    </>
  ),
  halveit: (
    <>
      <path d="M8 24h32" />
      <circle cx="24" cy="11" r="5" />
      <circle cx="24" cy="37" r="5" />
    </>
  ),
  clock: (
    <>
      <circle cx="24" cy="24" r="18" />
      <path d="M24 12v12l9 6" />
    </>
  ),
  bobs27: (
    <>
      <circle cx="24" cy="24" r="18" />
      <circle cx="24" cy="24" r="12" />
      <text x="24" y="29" class="glyph small">
        27
      </text>
    </>
  ),
};

export const GameIcon = ({ id }: { id: string }) => (
  <svg class="game-icon" viewBox="0 0 48 48" aria-hidden="true">
    {ICONS[id]}
  </svg>
);
