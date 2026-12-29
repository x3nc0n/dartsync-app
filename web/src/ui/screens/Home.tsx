import { GAMES, getGame } from "../../core/games";
import { replay } from "../../core/match";
import { TopBar, go, store } from "../common";
import { GameIcon } from "../icons";

export function Home() {
  const saved = store.current();
  let resume: { name: string; detail: string } | undefined;
  if (saved) {
    try {
      const match = replay(saved.config, saved.events);
      resume = {
        name: getGame(saved.config.gameId).name,
        detail: match.winners ? "Finished · view result" : `Round ${match.round} · ${saved.config.players[match.player].name} to throw`,
      };
    } catch {
      store.clearCurrent();
    }
  }

  return (
    <div class="screen">
      <TopBar title="DartSync" back={null}>
        <nav>
          <button onClick={() => go("/players")}>👥 Players</button>
          <button onClick={() => go("/history")}>🏆 History</button>
          <button class="icon" aria-label="Settings" onClick={() => go("/settings")}>
            ⚙
          </button>
        </nav>
      </TopBar>
      <main class="home">
        {resume && (
          <button class="resume" onClick={() => go("/play")}>
            <strong>▶ Resume {resume.name}</strong>
            <span>{resume.detail}</span>
          </button>
        )}
        <div class="games">
          {GAMES.map((g) => (
            <button key={g.id} class="game-card" style={{ "--c": g.accent }} onClick={() => go(`/setup/${g.id}`)}>
              <GameIcon id={g.id} />
              <strong>{g.name}</strong>
              <span>{g.tagline}</span>
              <em>{g.group}</em>
            </button>
          ))}
        </div>
      </main>
    </div>
  );
}
