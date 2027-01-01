import { render } from "preact";
import { useEffect, useState } from "preact/hooks";
import { getGame } from "../../src/core/games";
import { context, replay, teamForPlayer } from "../../src/core/match";
import { segment } from "../../src/core/segments";
import { average, mpr, ppg, winRate, type HistoryEntry, type Profile, type ProfileStats } from "../../src/services/store";
import { Board as Dartboard } from "../../src/ui/Board";
import { Avatar, Segmented, go, useRoute } from "../../src/ui/common";
import { figures, percent } from "../../src/ui/figures";
import type { Board } from "../venue";
import { api, session } from "./api";
import "@fontsource/barlow-condensed/latin-700.css";
import "@fontsource/barlow-condensed/latin-800.css";
import "../../src/ui/styles.css";
import "./admin.css";

interface Overview {
  venue: string;
  boards: Board[];
  totals: { players: number; matches: number; today: number };
}

/** Fetch now and then every `every` milliseconds. `reload` fetches again after a change. */
function usePolled<T>(path: string, every: number) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState("");
  const [version, setVersion] = useState(0);
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    let stopped = false;
    const load = async () => {
      try {
        const next = await api<T>(path);
        if (stopped) return;
        setData(() => next);
        setError("");
      } catch (e) {
        if (stopped) return;
        setError((e as Error).message);
      }
      timer = setTimeout(load, every);
    };
    void load();
    return () => {
      stopped = true;
      clearTimeout(timer);
    };
  }, [path, version]);
  return { data, error, reload: () => setVersion((v) => v + 1) };
}

/** Run a change and show why if it fails. */
async function act(change: () => Promise<unknown>) {
  try {
    await change();
  } catch (e) {
    alert((e as Error).message);
  }
}

const when = (at: number) => new Date(at).toLocaleString([], { dateStyle: "medium", timeStyle: "short" });

function SignIn({ onDone }: { onDone: () => void }) {
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const submit = async (e: Event) => {
    e.preventDefault();
    try {
      session.token = (await api<{ token: string }>("admin/login", "POST", { password })).token;
      onDone();
    } catch (err) {
      setError((err as Error).message);
    }
  };
  return (
    <form class="signin panel" onSubmit={submit}>
      <h1>DartSync venue</h1>
      <input type="password" value={password} autoFocus aria-label="Admin password" placeholder="Admin password" onInput={(e) => setPassword(e.currentTarget.value)} />
      <button type="submit" class="primary big" disabled={!password}>
        Sign in
      </button>
      <p role="alert">{error}</p>
    </form>
  );
}

function LiveMatch({ board }: { board: Board }) {
  const { config, events } = board.match!;
  const game = getGame(config.gameId);
  const match = replay(config, events);
  const ctx = context(config, match);
  return (
    <>
      <p class="live-game" style={{ "--c": game.accent }}>
        <span class="swatch" />
        {game.name}
        <span>{match.winners ? "Finished" : `Round ${match.round}`}</span>
      </p>
      <ol class="live-players">
        {config.players.map((p, i) => (
          <li key={p.id} class={match.winners?.includes(teamForPlayer(config, i)) ? "won" : i === match.player && !match.winners ? "active" : ""} style={{ "--p": p.color }}>
            <Avatar player={p} size="sm" />
            <span class="grow">{p.name}{config.teams ? ` · Team ${teamForPlayer(config, i) + 1}` : ""}</span>
            <strong class="score">{game.view(match.data, teamForPlayer(config, i), ctx).main}</strong>
          </li>
        ))}
      </ol>
      <p class="live-turn" aria-label="Current turn">
        {[0, 1, 2].map((i) => (
          <span key={i} class="slot">
            {match.turn.darts[i] === undefined ? "" : segment(match.turn.darts[i]).name}
          </span>
        ))}
      </p>
    </>
  );
}

function Live({ overview }: { overview: Overview }) {
  const { boards, totals } = overview;
  if (!boards.length) {
    return (
      <p class="empty">
        No boards are paired yet. <a href="#/boards">Get a pairing code</a>, then enter it under Settings on a board.
      </p>
    );
  }
  return (
    <>
      <p class="summary">
        {boards.filter((b) => b.online).length} of {boards.length} boards online · {totals.today} games finished today · {totals.matches} in all
      </p>
      <div class="live">
        {boards.map((b) => (
          <section key={b.id} class={`panel ${b.online ? "" : "offline"}`} aria-label={b.name}>
            <header>
              <h2 class="grow">{b.name}</h2>
              <span class={`status ${b.online ? (b.boardConnected ? "ready" : "idle") : ""}`}>
                {b.online ? (b.boardConnected ? "Board ready" : "No board connected") : "Offline"}
              </span>
            </header>
            {b.match ? <LiveMatch board={b} /> : <p>{b.online ? "Waiting for a game" : `Last seen ${when(b.lastSeen)}`}</p>}
          </section>
        ))}
      </div>
    </>
  );
}

const COLUMNS: { label: string; value: (s: ProfileStats) => number | null; format: (v: number) => string }[] = [
  { label: "Games", value: (s) => s.games, format: String },
  { label: "Win %", value: (s) => (s.contested ? winRate(s) : null), format: percent },
  { label: "PPD", value: (s) => (s.x01Darts ? average(s) / 3 : null), format: (v) => v.toFixed(2) },
  { label: "PPR", value: (s) => (s.x01Darts ? average(s) : null), format: (v) => v.toFixed(1) },
  { label: "MPR", value: (s) => (s.cricketTurns ? mpr(s) : null), format: (v) => v.toFixed(2) },
  { label: "PPG", value: (s) => (s.countUpGames ? ppg(s) : null), format: (v) => v.toFixed(1) },
  { label: "180s", value: (s) => s.ton80, format: String },
  { label: "Checkout", value: (s) => s.bestCheckout || null, format: String },
];

const RANGES = [
  { value: 0, label: "All time" },
  { value: 30, label: "30 days" },
  { value: 7, label: "7 days" },
];

function Players({ selected }: { selected?: string }) {
  const [days, setDays] = useState(0);
  const [sort, setSort] = useState(0);
  const [name, setName] = useState("");
  const { data, error, reload } = usePolled<{ players: Profile[] }>(`admin/players?days=${days}`, 10_000);
  if (!data) return <p class="empty">{error || "Loading players…"}</p>;

  const column = COLUMNS[sort];
  const ranked = [...data.players].sort(
    (a, b) => (column.value(b.stats) ?? -1) - (column.value(a.stats) ?? -1) || a.name.localeCompare(b.name),
  );
  const player = data.players.find((p) => p.id === selected);

  const create = (e: Event) => {
    e.preventDefault();
    if (!name.trim()) return;
    void act(async () => {
      await api("admin/players", "POST", { name: name.trim() });
      setName("");
      reload();
    });
  };

  return (
    <div class={`players ${player ? "with-detail" : ""}`}>
      <div>
        <div class="toolbar">
          <Segmented value={days} choices={RANGES} onChange={setDays} />
          <form class="add" onSubmit={create}>
            <input value={name} maxLength={16} placeholder="New player name" aria-label="New player name" onInput={(e) => setName(e.currentTarget.value)} />
            <button type="submit" disabled={!name.trim()}>
              Add player
            </button>
          </form>
        </div>
        {error && <p class="warning">{error}</p>}
        {!ranked.length ? (
          <p class="empty">No players yet. They appear here when a paired board syncs, or add one above.</p>
        ) : (
          <div class="table">
            <table>
              <thead>
                <tr>
                  <th scope="col">Player</th>
                  {COLUMNS.map((c, i) => (
                    <th scope="col" key={c.label} aria-sort={i === sort ? "descending" : "none"}>
                      <button class="sort" onClick={() => setSort(i)}>
                        {c.label}
                      </button>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {ranked.map((p) => (
                  <tr key={p.id} class={p.id === selected ? "selected" : ""}>
                    <th scope="row">
                      <a href={`#/players/${p.id}`}>
                        <Avatar player={p} size="sm" />
                        {p.name}
                      </a>
                    </th>
                    {COLUMNS.map((c, i) => {
                      const value = c.value(p.stats);
                      return (
                        <td key={c.label} class={i === sort ? "sorted" : ""}>
                          {value === null ? "–" : c.format(value)}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {player && <PlayerPanel key={player.id} player={player} others={data.players.filter((p) => p.id !== player.id)} reload={reload} />}
    </div>
  );
}

function PlayerPanel({ player, others, reload }: { player: Profile; others: Profile[]; reload: () => void }) {
  const change = (path: string, method: string, body?: unknown, then = reload) =>
    act(async () => {
      await api(`admin/players/${player.id}${path}`, method, body);
      then();
    });
  const close = () => {
    go("/players");
    reload();
  };

  return (
    <aside class="panel">
      <header>
        <Avatar player={player} />
        <h2 class="grow">{player.name}</h2>
        <button class="icon" aria-label="Close" onClick={() => go("/players")}>
          ✕
        </button>
      </header>
      <div class="heatmap">
        <Dartboard heat={player.stats.hits} />
      </div>
      <dl class="figures">
        {figures(player).map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
      <label>
        Name
        <input
          value={player.name}
          maxLength={16}
          onChange={(e) => {
            const name = e.currentTarget.value.trim();
            if (name) void change("", "POST", { name });
          }}
        />
      </label>
      {others.length > 0 && (
        <label>
          Duplicate of another player? Merge into
          <select
            value=""
            onChange={(e) => {
              const into = others.find((p) => p.id === e.currentTarget.value);
              if (into && confirm(`Move all of ${player.name}'s games to ${into.name}? This can't be undone.`)) {
                void change("/merge", "POST", { into: into.id }, close);
              } else e.currentTarget.value = "";
            }}
          >
            <option value="">Choose a player…</option>
            {others.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <button
        class="danger"
        onClick={() => {
          if (confirm(`Delete ${player.name} from the venue and every board?`)) void change("", "DELETE", undefined, close);
        }}
      >
        Delete player
      </button>
    </aside>
  );
}

function Boards({ overview, reload }: { overview: Overview; reload: () => void }) {
  const [code, setCode] = useState<{ code: string; expiresAt: number }>();
  return (
    <div class="columns">
      <section class="panel">
        <h2>Add a board</h2>
        {code && code.expiresAt > Date.now() ? (
          <>
            <p class="code" aria-label="Pairing code">
              {code.code}
            </p>
            <p>
              On the board open Settings, find Venue server, and enter{" "}
              {["localhost", "127.0.0.1"].includes(location.hostname) ? (
                "this computer's network address (not localhost)"
              ) : (
                <code>{location.origin}</code>
              )}{" "}
              with this code. It works once, until {new Date(code.expiresAt).toLocaleTimeString([], { timeStyle: "short" })}.
            </p>
          </>
        ) : (
          <p>Each board is paired once with a single-use code.</p>
        )}
        <button class="primary" onClick={() => void act(async () => setCode(await api("admin/codes", "POST", {})))}>
          {code ? "New code" : "Get a pairing code"}
        </button>
      </section>
      <section class="panel">
        <h2>Paired boards</h2>
        {!overview.boards.length && <p>None yet.</p>}
        <ul class="boards">
          {overview.boards.map((b) => (
            <li key={b.id}>
              <span class="grow">
                <input
                  value={b.name}
                  maxLength={32}
                  aria-label="Board name"
                  onChange={(e) => {
                    const name = e.currentTarget.value.trim();
                    if (name) void act(async () => api(`admin/boards/${b.id}`, "POST", { name })).then(reload);
                  }}
                />
                <small>
                  {b.platform === "android" ? "Android app" : "Web app"} · {b.online ? "online" : `last seen ${when(b.lastSeen)}`}
                </small>
              </span>
              <button
                class="danger"
                onClick={() => {
                  if (confirm(`Unpair ${b.name}? It keeps its own players but stops syncing.`)) {
                    void act(() => api(`admin/boards/${b.id}`, "DELETE")).then(reload);
                  }
                }}
              >
                Unpair
              </button>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

function Data() {
  const { data, reload } = usePolled<{ history: HistoryEntry[] }>("admin/matches", 30_000);
  const [message, setMessage] = useState("");

  const exportData = () =>
    act(async () => {
      const link = document.createElement("a");
      link.href = URL.createObjectURL(new Blob([JSON.stringify(await api("admin/export"))], { type: "application/json" }));
      link.download = `dartsync-venue-${new Date().toISOString().slice(0, 10)}.json`;
      link.click();
      URL.revokeObjectURL(link.href);
    });

  const importData = async (input: HTMLInputElement) => {
    const file = input.files?.[0];
    if (!file) return;
    try {
      await api("admin/import", "POST", JSON.parse(await file.text()));
      setMessage("Backup imported. Players and games already here were left as they were.");
      reload();
    } catch (e) {
      setMessage((e as Error).message);
    }
    input.value = "";
  };

  return (
    <div class="columns">
      <section class="panel">
        <h2>Backup</h2>
        <p>Players and recent games, in the same format the boards use. The server's data folder holds everything.</p>
        <button onClick={exportData}>Export backup</button>
        <label class="button">
          Import backup
          <input type="file" accept="application/json,.json" hidden onChange={(e) => importData(e.currentTarget)} />
        </label>
        <button
          class="danger"
          onClick={() => {
            if (!confirm("Clear every game and reset every player's stats, on the venue and all boards? Export a backup first.")) return;
            void act(() => api("admin/reset", "POST")).then(() => {
              setMessage("Stats reset.");
              reload();
            });
          }}
        >
          Reset stats
        </button>
        <p role="status">{message}</p>
      </section>
      <section class="panel">
        <h2>Recent games</h2>
        {!data?.history.length && <p>No games yet.</p>}
        <ul class="matches">
          {data?.history.slice(0, 100).map((h) => (
            <li key={h.id}>
              <span class="grow">
                <strong>{getGame(h.gameId).name}</strong>
                {h.players.map((p, i) => `${h.winners.includes(teamForPlayer(h, i)) && teamForPlayer(h, i) >= 0 && h.players.length > 1 ? "🏆 " : ""}${p.name}${h.teams ? ` (Team ${teamForPlayer(h, i) + 1})` : ""} ${h.results[i]}`).join(" · ")}
              </span>
              <small>{when(h.at)}</small>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

const TABS = [
  { id: "", label: "Live boards" },
  { id: "players", label: "Players" },
  { id: "boards", label: "Boards" },
  { id: "data", label: "Data" },
];

function Dashboard({ onSignOut }: { onSignOut: () => void }) {
  const [page, arg] = useRoute();
  const { data, error, reload } = usePolled<Overview>("admin/overview", page === "" ? 2000 : 10_000);
  useEffect(() => {
    if (data) document.title = `${data.venue} · DartSync`;
  }, [data?.venue]);

  return (
    <div class="screen">
      <header class="topbar">
        <h1>{data?.venue ?? "DartSync venue"}</h1>
        <nav>
          {TABS.map((t) => (
            <a key={t.id} class={`button ${page === t.id ? "on" : ""}`} href={`#/${t.id}`} aria-current={page === t.id ? "page" : undefined}>
              {t.label}
            </a>
          ))}
        </nav>
        <div class="spacer" />
        {page === "" && <button onClick={() => void document.documentElement.requestFullscreen()}>Full screen</button>}
        <button onClick={onSignOut}>Sign out</button>
      </header>
      <main class="admin">
        {error && <p class="warning">{error}</p>}
        {page === "players" ? (
          <Players selected={arg} />
        ) : page === "data" ? (
          <Data />
        ) : !data ? (
          <p class="empty">Loading…</p>
        ) : page === "boards" ? (
          <Boards overview={data} reload={reload} />
        ) : (
          <Live overview={data} />
        )}
      </main>
    </div>
  );
}

function App() {
  const [signedIn, setSignedIn] = useState(!!session.token);
  session.onExpired = () => setSignedIn(false);
  if (!signedIn) return <SignIn onDone={() => setSignedIn(true)} />;
  return (
    <Dashboard
      onSignOut={() => {
        session.token = null;
        setSignedIn(false);
      }}
    />
  );
}

render(<App />, document.getElementById("app")!);
