import { render } from "preact";
import { useEffect } from "preact/hooks";
import { GAMES } from "./core/games";
import { board } from "./services/ble";
import { configureSound } from "./services/sound";
import { store, sync, useRoute, useSync } from "./ui/common";
import { History } from "./ui/screens/History";
import { Home } from "./ui/screens/Home";
import { Play } from "./ui/screens/Play";
import { PlayerDetail, Players } from "./ui/screens/Players";
import { Settings } from "./ui/screens/Settings";
import { Setup } from "./ui/screens/Setup";
import "@fontsource/barlow-condensed/latin-700.css";
import "@fontsource/barlow-condensed/latin-800.css";
import "./ui/styles.css";

function App() {
  const [page, arg] = useRoute();
  useSync();
  useEffect(() => {
    configureSound(store.settings());
    void board.autoConnect();
    board.subscribe(() => sync.report({ boardConnected: board.state === "connected" }));
    sync.report({ match: store.current() });
    sync.start();
    // Ask the browser not to evict player profiles when the device runs low on space.
    void navigator.storage?.persist?.().catch(() => {});
  }, []);
  useEffect(() => scrollTo(0, 0), [page, arg]);

  if (page === "setup" && GAMES.some((g) => g.id === arg)) return <Setup key={arg} gameId={arg} />;
  if (page === "play") return <Play />;
  if (page === "players") return arg ? <PlayerDetail key={arg} id={arg} /> : <Players />;
  if (page === "history") return <History />;
  if (page === "settings") return <Settings />;
  return <Home />;
}

// Dense 8" tablets such as the ThinkSmart View report only ~788x492 CSS px, so lay the page
// out at the 960x600 design size and let the browser scale it down to fit.
const portrait = matchMedia("(orientation: portrait)");
function fitViewport() {
  const short = Math.min(screen.width, screen.height);
  const width = short >= 480 && short < 600 ? (portrait.matches ? 600 : 960) : null;
  if (width) {
    document.querySelector('meta[name="viewport"]')?.setAttribute("content", `width=${width}, viewport-fit=cover`);
  }
}
fitViewport();
portrait.addEventListener("change", fitViewport);

render(<App />, document.getElementById("app")!);

if ("serviceWorker" in navigator && import.meta.env.PROD) {
  void navigator.serviceWorker.register("./sw.js").catch(() => {});
}
