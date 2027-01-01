import { useEffect, useRef, useState } from "preact/hooks";
import { defaultOptions, getGame } from "../../core/games";
import { botThrow } from "../../core/geometry";
import { replay } from "../../core/match";
import { segment, triple, type SegmentId, BUTTON } from "../../core/segments";
import type { Options, PlayerInfo } from "../../core/types";
import { board } from "../../services/ble";
import { AVATARS, Avatar, COLORS, Modal, Segmented, TopBar, go, pick, store, useRefresh } from "../common";
import { Board } from "../Board";

const BOT_NAMES = ["Easy Bot", "Club Bot", "Pro Bot"];
const lastKey = (gameId: string) => `dartsync.setup.${gameId}`;

interface Last {
  options: Options;
  players: PlayerInfo[];
  teamMode?: boolean;
  teamCount?: number;
  teamByPlayerId?: Record<string, number>;
}

function loadLast(gameId: string): Partial<Last> {
  try {
    return JSON.parse(localStorage.getItem(lastKey(gameId)) ?? "{}") as Last;
  } catch {
    return {};
  }
}

export function startMatch(gameId: string, options: Options, players: PlayerInfo[], teams?: number[]) {
  // A finished match still on screen must not be lost when starting another.
  const previous = store.current();
  if (previous) store.record(previous.config, replay(previous.config, previous.events), previous.events);
  const seed = crypto.getRandomValues(new Uint32Array(1))[0];
  store.saveCurrent({ config: { gameId, options, players, teams, seed, startedAt: Date.now() }, events: [] });
  go("/play");
}

export function Setup({ gameId }: { gameId: string }) {
  const game = getGame(gameId);
  const refresh = useRefresh();
  const profiles = store.profiles();
  const previous = loadLast(gameId);
  const [options, setOptions] = useState<Options>(() => ({ ...defaultOptions(game), ...previous.options }));
  const [selected, setSelected] = useState<PlayerInfo[]>(() =>
    (previous.players ?? [])
      .flatMap((p) => {
        const profile = profiles.find((x) => x.id === p.id);
        if (profile) return [{ id: profile.id, name: profile.name, color: profile.color, avatar: profile.avatar }];
        return p.id.startsWith("guest-") || p.bot ? [p] : [];
      })
      .slice(0, game.max),
  );
  const [teamMode, setTeamMode] = useState(previous.teamMode ?? false);
  const [teamCount, setTeamCount] = useState(Math.max(2, previous.teamCount ?? 2));
  const [teamByPlayerId, setTeamByPlayerId] = useState<Record<string, number>>(() => previous.teamByPlayerId ?? {});
  const [name, setName] = useState("");
  const [ordering, setOrdering] = useState(false);
  const full = selected.length >= game.max;

  const toggle = (p: PlayerInfo) => {
    if (selected.some((x) => x.id === p.id)) {
      setSelected(selected.filter((x) => x.id !== p.id));
      setTeamByPlayerId((map) => {
        const next = { ...map };
        delete next[p.id];
        return next;
      });
    } else if (selected.length < game.max) {
      setSelected([...selected, p]);
      setTeamByPlayerId((teams) => ({ ...teams, [p.id]: 0 }));
    }
  };

  const create = (e: Event) => {
    e.preventDefault();
    const trimmed = name.trim();
    if (!trimmed) return;
    const n = profiles.length;
    const profile = store.addProfile(trimmed, pick(COLORS, n), pick(AVATARS, n));
    setName("");
    if (!full) toggle({ id: profile.id, name: profile.name, color: profile.color, avatar: profile.avatar });
    refresh();
  };

  const addGuest = () => {
    const n = [1, 2, 3, 4, 5, 6, 7, 8, 9].find((i) => !selected.some((p) => p.name === `Guest ${i}`)) ?? 1;
    toggle({ id: `guest-${n}-${Date.now()}`, name: `Guest ${n}`, color: pick(COLORS, selected.length + 3), avatar: "🙂" });
  };

  const addBot = (level: number) =>
    toggle({ id: `bot-${level}-${Date.now()}`, name: BOT_NAMES[level - 1], color: "#8d99ae", avatar: "🤖", bot: level });

  const move = (i: number) =>
    setSelected((list) => {
      const next = [...list];
      [next[i - 1], next[i]] = [next[i], next[i - 1]];
      return next;
    });

  const shuffle = () => setSelected((list) => [...list].map((p) => [Math.random(), p] as const).sort((a, b) => a[0] - b[0]).map(([, p]) => p));

  const start = () => {
    const teams = teamMode ? selected.map((p) => teamByPlayerId[p.id] ?? 0) : undefined;
    localStorage.setItem(lastKey(gameId), JSON.stringify({ options, players: selected, teamMode, teamCount, teamByPlayerId }));
    startMatch(gameId, options, selected, teams);
  };
  const teamSizes = Array.from({ length: teamCount }, (_, team) => selected.filter((p) => (teamByPlayerId[p.id] ?? 0) === team).length);
  const teamsValid = !teamMode || (teamCount >= 2 && teamSizes.every((size) => size > 0) && teamSizes.some((size) => size > 1));
  const assignTeam = (id: string, team: number) => setTeamByPlayerId((map) => ({ ...map, [id]: team }));

  return (
    <div class="screen" style={{ "--c": game.accent }}>
      <TopBar title={game.name} />
      <main class="setup">
        <section class="panel">
          <h2>Players</h2>
          <div class="chips">
            {profiles.map((p) => (
              <button key={p.id} class={`chip ${selected.some((x) => x.id === p.id) ? "on" : ""}`} onClick={() => toggle({ id: p.id, name: p.name, color: p.color, avatar: p.avatar })}>
                <Avatar player={p} size="sm" />
                {p.name}
              </button>
            ))}
            <button class="chip ghost" disabled={full} onClick={addGuest}>
              + Guest
            </button>
            {[1, 2, 3].map((level) => (
              <button key={level} class="chip ghost" disabled={full} onClick={() => addBot(level)}>
                🤖 {BOT_NAMES[level - 1]}
              </button>
            ))}
          </div>
          <form class="add" onSubmit={create}>
            <input
              value={name}
              maxLength={16}
              placeholder="New player name"
              aria-label="New player name"
              enterKeyHint="done"
              onInput={(e) => setName(e.currentTarget.value)}
              // Closes the on-screen keyboard, even when the name is still empty.
              onKeyDown={(e) => e.key === "Enter" && e.currentTarget.blur()}
            />
            <button type="submit" disabled={!name.trim()}>
              Save player
            </button>
          </form>

          <ol class="order">
            {selected.map((p, i) => (
              <li key={p.id}>
                <span class="pos">{i + 1}</span>
                <Avatar player={p} size="sm" />
                <span class="grow">{p.name}</span>
                {teamMode && (
                  <select aria-label={`${p.name} team`} value={teamByPlayerId[p.id] ?? 0} onChange={(e) => assignTeam(p.id, Number(e.currentTarget.value))}>
                    {Array.from({ length: teamCount }, (_, team) => (
                      <option key={team} value={team}>Team {team + 1}</option>
                    ))}
                  </select>
                )}
                <button class="icon small" aria-label={`Move ${p.name} up`} disabled={i === 0} onClick={() => move(i)}>
                  ↑
                </button>
                <button class="icon small" aria-label={`Remove ${p.name}`} onClick={() => toggle(p)}>
                  ✕
                </button>
              </li>
            ))}
          </ol>
          <div class="row">
              <button class={`team-toggle ${teamMode ? "on" : ""}`} onClick={() => setTeamMode((enabled) => !enabled)}>
                {teamMode ? "Teams on" : "Play as teams"}
              </button>
              {teamMode && (
                <>
                  <button disabled={teamCount >= selected.length || teamCount >= game.max} onClick={() => setTeamCount((count) => count + 1)}>
                    + Add team
                  </button>
                  {teamCount > 2 && teamSizes[teamCount - 1] === 0 && (
                    <button onClick={() => setTeamCount((count) => count - 1)}>Remove empty Team {teamCount}</button>
                  )}
                </>
              )}
          </div>
          {teamMode && !teamsValid && (
              <p class="team-help" role="status">
                Assign every team at least one player, and put at least two players on one team.
              </p>
          )}
          {selected.length > 1 && (
            <div class="row">
              <button onClick={shuffle}>🔀 Shuffle</button>
              <button onClick={() => setOrdering(true)}>🎯 Throw for order</button>
            </div>
          )}
        </section>

        <section class="panel side">
          {game.options.map((o) => (
            <div class="option" key={o.key}>
              <label>{o.label}</label>
              <Segmented value={options[o.key]} choices={o.choices} onChange={(v) => setOptions({ ...options, [o.key]: v })} />
            </div>
          ))}
          <details class="rules">
            <summary>How to play</summary>
            <ul>
              {game.rules.map((r) => (
                <li key={r}>{r}</li>
              ))}
            </ul>
          </details>
          <button class="primary big" disabled={selected.length < game.min || !teamsValid} onClick={start}>
            {selected.length < game.min ? `Pick ${game.min - selected.length} more` : !teamsValid ? "Set up teams to continue" : "Start game"}
          </button>
        </section>
      </main>
      {ordering && (
        <OrderThrow
          players={selected}
          onClose={() => setOrdering(false)}
          onDone={(order) => {
            setSelected(order);
            setOrdering(false);
          }}
        />
      )}
    </div>
  );
}

/** Each player throws one dart; the highest value goes first. */
function OrderThrow({ players, onDone, onClose }: { players: PlayerInfo[]; onDone: (p: PlayerInfo[]) => void; onClose: () => void }) {
  const [hits, setHits] = useState<SegmentId[]>([]);
  const current = players[hits.length];

  const add = useRef<(id: SegmentId) => void>(() => {});
  add.current = (id) => {
    if (id !== BUTTON) setHits((h) => (h.length < players.length ? [...h, id] : h));
  };

  useEffect(() => board.onHit((id) => add.current(id)), []);
  useEffect(() => {
    if (!current?.bot) return;
    const timer = setTimeout(() => add.current(botThrow(triple(20), current.bot!)), 800);
    return () => clearTimeout(timer);
  }, [hits.length]);

  const ranked = players
    .map((p, i) => ({ p, id: hits[i] }))
    .sort((a, b) => segment(b.id).value - segment(a.id).value);

  return (
    <Modal title="Throw for order" onClose={onClose}>
      <div class="order-throw">
        <Board onHit={current && !current.bot ? (id) => add.current(id) : undefined} />
        <div>
          <p class="lead">{current ? `${current.name}, throw one dart` : "Order decided"}</p>
          <ol class="order">
            {(current ? players.map((p, i) => ({ p, id: hits[i] })) : ranked).map(({ p, id }, i) => (
              <li key={p.id} class={current?.id === p.id ? "active" : ""}>
                <span class="pos">{i + 1}</span>
                <Avatar player={p} size="sm" />
                <span class="grow">{p.name}</span>
                <strong>{id === undefined ? "–" : segment(id).name}</strong>
              </li>
            ))}
          </ol>
          <div class="row">
            <button disabled={!hits.length} onClick={() => setHits(hits.slice(0, -1))}>
              Undo
            </button>
            <button class="primary" disabled={!!current} onClick={() => onDone(ranked.map((r) => r.p))}>
              Use this order
            </button>
          </div>
        </div>
      </div>
    </Modal>
  );
}
