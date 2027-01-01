import { useState } from "preact/hooks";
import { getGame } from "../../core/games";
import { teamForPlayer } from "../../core/match";
import { average, mpr, winRate, type HistoryEntry, type Profile } from "../../services/store";
import { Avatar, Segmented, TopBar, go, store } from "../common";

type Board = "wins" | "rate" | "avg" | "mpr";

const BOARDS: { value: Board; label: string }[] = [
  { value: "wins", label: "Wins" },
  { value: "rate", label: "Win rate" },
  { value: "avg", label: "01 average" },
  { value: "mpr", label: "Cricket MPR" },
];

const METRIC: Record<Board, { value: (p: Profile) => number; show: (p: Profile) => string; has: (p: Profile) => boolean }> = {
  wins: { value: (p) => p.stats.wins, show: (p) => String(p.stats.wins), has: (p) => p.stats.contested > 0 },
  rate: { value: (p) => winRate(p.stats), show: (p) => `${Math.round(winRate(p.stats) * 100)}%`, has: (p) => p.stats.contested > 0 },
  avg: { value: (p) => average(p.stats), show: (p) => average(p.stats).toFixed(1), has: (p) => p.stats.x01Darts > 0 },
  mpr: { value: (p) => mpr(p.stats), show: (p) => mpr(p.stats).toFixed(2), has: (p) => p.stats.cricketTurns > 0 },
};

const when = (at: number) => new Date(at).toLocaleString(undefined, { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" });

function describe(h: HistoryEntry) {
  if (h.players.length === 1) return `${h.players[0].name} · ${h.results[0]}`;
  if (h.teams) {
    const winners = h.winners.map((team) => `Team ${team + 1} (${h.players.filter((_, i) => teamForPlayer(h, i) === team).map((p) => p.name).join(", ")})`);
    return h.winners.length > 1 ? `Draw between ${winners.join(" and ")}` : `${winners[0]} wins`;
  }
  if (h.winners.length > 1) return `Draw between ${h.winners.map((i) => h.players[i].name).join(" and ")}`;
  const winner = h.players[h.winners[0]];
  return `${winner.name} beat ${h.players.filter((p) => p !== winner).map((p) => p.name).join(", ")}`;
}

export function History() {
  const [boardKind, setBoard] = useState<Board>("wins");
  const metric = METRIC[boardKind];
  const ranked = store
    .profiles()
    .filter(metric.has)
    .sort((a, b) => metric.value(b) - metric.value(a));
  const history = store.history();

  return (
    <div class="screen">
      <TopBar title="History" />
      <main class="history">
        <section>
          <h2>Leaderboard</h2>
          <Segmented value={boardKind} choices={BOARDS} onChange={setBoard} />
          {ranked.length === 0 ? (
            <p class="empty">Finish a game with saved players to start the leaderboard.</p>
          ) : (
            <ol class="list">
              {ranked.map((p, i) => (
                <li key={p.id}>
                  <button class="row-link" onClick={() => go(`/players/${p.id}`)}>
                    <span class="pos">{i + 1}</span>
                    <Avatar player={p} size="sm" />
                    <span class="grow">{p.name}</span>
                    <span class="figure">{metric.show(p)}</span>
                  </button>
                </li>
              ))}
            </ol>
          )}
        </section>
        <section>
          <h2>Recent games</h2>
          {history.length === 0 ? (
            <p class="empty">Finished games appear here.</p>
          ) : (
            <ul class="list">
              {history.slice(0, 40).map((h) => (
                <li key={h.id} class="entry">
                  <strong>{getGame(h.gameId).name}</strong>
                  <span class="grow">{describe(h)}</span>
                  <small>{when(h.at)}</small>
                </li>
              ))}
            </ul>
          )}
        </section>
      </main>
    </div>
  );
}
