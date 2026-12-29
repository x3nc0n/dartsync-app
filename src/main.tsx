import { render } from "preact";
import { useEffect } from "preact/hooks";
import { GAMES } from "./core/games";
import { board } from "./services/ble";
import { configureSound } from "./services/sound";
import { store, useRoute } from "./ui/common";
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
  useEffect(() => {
    configureSound(store.settings());
    void board.autoConnect();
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

render(<App />, document.getElementById("app")!);

if ("serviceWorker" in navigator && import.meta.env.PROD) {
  void navigator.serviceWorker.register("./sw.js").catch(() => {});
}
