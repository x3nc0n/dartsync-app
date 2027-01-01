import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import { getGame } from "../../core/games";
import { botThrow } from "../../core/geometry";
import { context, replay, teamCount, teamForPlayer, teamMembers, type MatchState } from "../../core/match";
import { BUTTON, DBL_BULL, BULL, MISS, segment, type SegmentId } from "../../core/segments";
import { NEXT, type GameDef, type MatchConfig, type MatchEvent } from "../../core/types";
import { board } from "../../services/ble";
import { blip, configureSound, play, say } from "../../services/sound";
import { Board } from "../Board";
import { Avatar, BoardButton, go, store, sync } from "../common";
import { Confetti } from "../Confetti";
import { startMatch } from "./Setup";

const SPOKEN = ["", "", "Double", "Triple"];

export function Play() {
  const saved = useMemo(() => store.current(), []);
  useEffect(() => {
    if (!saved) go("/");
  }, []);
  if (!saved) return null;
  return <Match key={saved.config.startedAt} config={saved.config} initial={saved.events} />;
}

interface Popup {
  key: number;
  title: string;
  detail?: string;
  big?: boolean;
}

function announce(config: MatchConfig, match: MatchState, event: MatchEvent): Omit<Popup, "key"> | undefined {
  if (event === NEXT || event === BUTTON) return match.winners ? (play("victory"), undefined) : undefined;
  const last = match.last;
  if (!last) return;
  const { segment: seg, result } = last;
  const turn = match.turn;
  const complete = match.turnOver && turn.darts.length === 3;
  const allMissed = complete && turn.darts.every((id) => id === MISS);
  const allTriple = complete && turn.darts.every((id) => segment(id).mult === 3);

  if (match.winners) play("victory");
  else if (result.bust) play("bust");
  else if (allMissed) play("all-miss");
  else if (allTriple) play("all-triple");
  else if (seg.id === MISS) play("miss");
  else if (seg.id === DBL_BULL) play("double-bull");
  else if (seg.id === BULL) play("bull");
  else if (config.gameId === "cricket" && result.marks) play("mark", Math.min(result.marks, 3));
  else blip(seg.mult);

  const note = match.turnNote ?? result.note;
  if (result.bust) {
    say("Bust");
    const why = result.note !== "BUST" ? result.note : undefined;
    return { title: "BUST", detail: why ?? "Score restored", big: true };
  }
  if (config.gameId === "x01" && match.turnOver && turn.score >= 100) {
    say(String(turn.score));
    return { title: String(turn.score), detail: turn.score === 180 ? "Maximum!" : "Ton plus", big: true };
  }
  if (note) {
    say(note.replace("!", ""));
    return { title: note, detail: seg.name, big: true };
  }
  say(match.turnOver && config.gameId === "x01" ? String(turn.score) : seg.num === 0 ? "Miss" : seg.num === 25 ? seg.name.replace("D-", "Double ") : `${SPOKEN[seg.mult]} ${seg.num}`);
  return { title: seg.name, detail: allMissed ? "Three misses" : undefined };
}

function useWakeLock() {
  useEffect(() => {
    let lock: WakeLockSentinel | undefined;
    let done = false;
    const request = async () => {
      if (document.visibilityState !== "visible") return;
      try {
        const next = await navigator.wakeLock?.request("screen");
        if (done) void next?.release();
        else lock = next;
      } catch {
        // The device may refuse, for example in battery saver.
      }
    };
    void request();
    document.addEventListener("visibilitychange", request);
    return () => {
      done = true;
      document.removeEventListener("visibilitychange", request);
      void lock?.release();
    };
  }, []);
}

function Match({ config, initial }: { config: MatchConfig; initial: MatchEvent[] }) {
  const game = getGame(config.gameId);
  const [events, setEvents] = useState(initial);
  const [popup, setPopup] = useState<Popup>();
  const [settings, setSettings] = useState(() => store.settings());
  const [saveFailed, setSaveFailed] = useState(false);
  const match = useMemo(() => replay(config, events), [config, events]);
  const player = config.players[match.player];
  const botTurn = !!player.bot && !match.winners;
  const previous = useRef(initial.length);

  configureSound(settings);
  useWakeLock();

  /** Append an event if it can change the match. */
  const push = (event: MatchEvent) =>
    setEvents((list) => {
      const now = replay(config, list);
      const next = event === NEXT || event === BUTTON;
      if (now.winners || (!next && now.turnOver)) return list;
      return [...list, next ? NEXT : event];
    });

  const fromBoard = useRef(push);
  fromBoard.current = (id: SegmentId) => {
    // Real darts are ignored while the computer is throwing.
    if (botTurn && !match.turnOver) return;
    push(id);
  };
  useEffect(() => board.onHit((id) => fromBoard.current(id)), []);

  // Saved synchronously so that closing the app right after a tap loses nothing.
  useLayoutEffect(() => setSaveFailed(!store.saveCurrent({ config, events })), [events]);
  useEffect(() => sync.report({ match: { config, events } }), [events]);

  useEffect(() => {
    if (events.length > previous.current) {
      const next = announce(config, match, events[events.length - 1]);
      setPopup(next && { ...next, key: events.length });
    } else if (events.length < previous.current) {
      setPopup(undefined);
    }
    previous.current = events.length;
  }, [events]);

  useEffect(() => {
    if (!popup) return;
    const timer = setTimeout(() => setPopup(undefined), popup.big ? 1600 : 800);
    return () => clearTimeout(timer);
  }, [popup?.key]);

  useEffect(() => {
    if (!botTurn) return;
    const timer = setTimeout(
      () => push(match.turnOver ? NEXT : botThrow(game.aim(match.data, context(config, match)), player.bot!)),
      match.turnOver ? 1600 : 900,
    );
    return () => clearTimeout(timer);
  }, [events]);

  const undo = () =>
    setEvents((list) => {
      let next = list.slice(0, -1);
      // Step back past computer throws, otherwise they would simply happen again.
      while (next.length && config.players[replay(config, next).player].bot) next = next.slice(0, -1);
      return next;
    });

  const leave = (rematch: boolean) => {
    store.record(config, match, events);
    store.clearCurrent();
    if (rematch) {
      const players = [...config.players.slice(1), config.players[0]];
      const teams = config.teams?.map((_, i) => config.teams![config.players.findIndex((p) => p.id === players[i].id)]);
      startMatch(config.gameId, config.options, players, teams);
    }
    else {
      sync.report({ match: null });
      go("/");
    }
  };

  const quit = () => {
    if (!events.length || confirm("Quit this game? It won't count toward stats.")) {
      store.clearCurrent();
      sync.report({ match: null });
      go("/");
    }
  };

  const toggleSound = () => {
    const next = { ...settings, sound: !settings.sound };
    store.saveSettings(next);
    setSettings(next);
  };

  const ctx = context(config, match);
  const hint = match.winners || match.turnOver ? undefined : game.hint?.(match.data, ctx);
  const highlight = match.winners || match.turnOver ? [] : (game.highlight?.(match.data, ctx) ?? []);
  const limit = game.maxRounds(config.options, teamCount(config));

  return (
    <div class="play" style={{ "--c": game.accent, "--p": player.color }}>
      <div class="board-side">
        <Board
          onHit={botTurn || match.turnOver || match.winners ? undefined : push}
          highlight={highlight}
          flash={match.last?.segment.id}
          flashKey={events.length}
          darts={match.turn.darts}
        />
        {popup && !match.winners && (
          <div key={popup.key} class={`popup ${popup.big ? "big" : ""}`} role="status">
            <strong>{popup.title}</strong>
            {popup.detail && <span>{popup.detail}</span>}
          </div>
        )}
      </div>

      <div class="score-side">
        <header class="play-head">
          <button class="icon" aria-label="Home" onClick={() => go("/")}>
            ‹
          </button>
          <div class="grow">
            <h1>{game.name}</h1>
            <span>
              Round {match.round}
              {limit ? ` of ${limit}` : ""}
            </span>
          </div>
          <button class="icon" aria-label={settings.sound ? "Mute" : "Unmute"} onClick={toggleSound}>
            {settings.sound ? "🔊" : "🔇"}
          </button>
          <BoardButton />
          <button class="icon" aria-label="Quit game" onClick={quit}>
            ✕
          </button>
        </header>
        {saveFailed && <p class="warning">Storage is full. This game will be lost if the app closes.</p>}

        {game.targets ? <MarksBoard game={game} config={config} match={match} /> : <ScoreCards game={game} config={config} match={match} />}

        <section class={`turn ${match.turnOver ? "over" : ""} ${match.turn.bust ? "bust" : ""}`} aria-label="Current turn">
          {[0, 1, 2].map((i) => {
            const id = match.turn.darts[i];
            return (
              <span key={i} class={`slot ${id === undefined ? "" : "hit"}`}>
                {id === undefined ? "" : segment(id).name}
              </span>
            );
          })}
          <output>{match.turn.bust ? "BUST" : match.turn.score}</output>
        </section>

        <p class="hint">
          {match.turnOver && !match.winners
            ? player.bot
              ? `${player.name} is done`
              : "Remove your darts, then press Next"
            : botTurn
              ? `${player.name} is throwing…`
              : (hint ?? `${player.name} to throw`)}
        </p>

        <footer class="actions">
          <button onClick={undo} disabled={!events.length}>
            ↶ Undo
          </button>
          <button onClick={() => push(MISS)} disabled={botTurn || match.turnOver || !!match.winners}>
            Miss
          </button>
          <button class={`primary ${match.turnOver ? "pulse" : ""}`} onClick={() => push(NEXT)} disabled={botTurn || !!match.winners}>
            Next player ›
          </button>
        </footer>
      </div>

      {match.winners && <Result game={game} config={config} match={match} onUndo={undo} onRematch={() => leave(true)} onDone={() => leave(false)} />}
    </div>
  );
}

interface BoardProps {
  game: GameDef<unknown>;
  config: MatchConfig;
  match: MatchState;
}

const rate = (config: MatchConfig, match: MatchState, i: number) => {
  const t = match.tally[i];
  // Include the turn in progress so the figure updates with every dart.
  const live = !match.turnOver && match.player === i ? match.turn : undefined;
  const darts = t.darts;
  if (config.gameId === "x01") {
    const score = t.score + (live?.score ?? 0);
    return darts ? `avg ${((score / darts) * 3).toFixed(1)}` : "avg –";
  }
  if (config.gameId === "cricket") {
    const turns = t.turns + (live?.darts.length ? 1 : 0);
    return turns ? `${((t.marks + (live?.marks ?? 0)) / turns).toFixed(1)} mpr` : "– mpr";
  }
  return undefined;
};

function ScoreCards({ game, config, match }: BoardProps) {
  const ctx = context(config, match);
  const groups = Array.from({ length: teamCount(config) }, (_, team) => teamMembers(config, team));
  return (
    <ol class={`cards n${Math.min(groups.length, 8)}`}>
      {groups.map((members, team) => {
        const p = config.players[members[0]];
        const view = game.view(match.data, team, ctx);
        const active = teamForPlayer(config, match.player) === team;
        const sub = [view.sub, ...(config.teams ? [] : members.map((i) => rate(config, match, i)))].filter(Boolean).join(" · ");
        return (
          <li key={p.id} class={`card ${active ? "active" : ""} ${view.out ? "out" : ""}`} style={{ "--p": p.color }} aria-current={active}>
            <span class="who">
              <Avatar player={p} size="sm" />
              <span>{config.teams ? `Team ${team + 1} · ${members.map((i) => config.players[i].name).join(", ")}` : p.name}</span>
            </span>
            <strong class="score">{view.main}</strong>
            <span class="sub">{sub}</span>
          </li>
        );
      })}
    </ol>
  );
}

const Mark = ({ n }: { n: number }) => (
  <svg class={`mark m${n}`} viewBox="0 0 24 24" role="img" aria-label={`${n} marks`}>
    {n >= 1 && <path d="M6 18L18 6" />}
    {n >= 2 && <path d="M6 6l12 12" />}
    {n >= 3 && <circle cx="12" cy="12" r="10" />}
  </svg>
);

function MarksBoard({ game, config, match }: BoardProps) {
  const ctx = context(config, match);
  const groups = Array.from({ length: teamCount(config) }, (_, team) => teamMembers(config, team));
  const views = groups.map((_, team) => game.view(match.data, team, ctx));
  return (
    <table class="marks">
      <thead>
        <tr>
          <th scope="col">{config.teams ? "Team" : "Player"}</th>
          {game.targets!.map((t, column) => (
            <th scope="col" key={t} class={views.every((v) => v.marks![column] >= 3) ? "dead" : ""}>
              {t === 25 ? "B" : t}
            </th>
          ))}
          <th scope="col">{config.options.mode === "noscore" ? "Marks" : "Pts"}</th>
        </tr>
      </thead>
      <tbody>
        {groups.map((members, team) => {
          const p = config.players[members[0]];
          return (
          <tr key={p.id} class={teamForPlayer(config, match.player) === team ? "active" : ""} style={{ "--p": p.color }}>
            <th scope="row">
              <span class="who">
                <Avatar player={p} size="sm" />
                <span>
                  {config.teams ? `Team ${team + 1} · ${members.map((i) => config.players[i].name).join(", ")}` : p.name}
                  {!config.teams && <small>{members.map((i) => rate(config, match, i)).filter(Boolean).join(" · ")}</small>}
                </span>
              </span>
            </th>
            {views[team].marks!.map((m, column) => (
              <td key={column}>
                <Mark n={m} />
              </td>
            ))}
            <td class="points">{views[team].main}</td>
          </tr>
          );
        })}
      </tbody>
    </table>
  );
}

function Result({ game, config, match, onUndo, onRematch, onDone }: BoardProps & { onUndo: () => void; onRematch: () => void; onDone: () => void }) {
  const winners = match.winners!;
  const ctx = context(config, match);
  const solo = teamCount(config) === 1;
  const title = solo ? "Finished!" : winners.length > 1 ? "It's a draw" : `${config.teams ? `Team ${winners[0] + 1}` : config.players[winners[0]].name} wins!`;
  return (
    <div class="result" role="dialog" aria-label={title}>
      <Confetti colors={[...winners.flatMap((team) => teamMembers(config, team)).map((i) => config.players[i].color), "#ffd166", "#f4f1de"]} />
      <div class="result-body">
        <div class="trophy">{winners.flatMap((team) => teamMembers(config, team)).map((i) => <Avatar key={i} player={config.players[i]} size="lg" />)}</div>
        <h2>{title}</h2>
        <table>
          <thead>
            <tr>
              <th>Player</th>
              <th>Result</th>
              <th>Darts</th>
              <th>Best turn</th>
            </tr>
          </thead>
          <tbody>
            {config.players.map((p, i) => (
              <tr key={p.id} class={winners.includes(teamForPlayer(config, i)) ? "won" : ""}>
                <th scope="row">
                  {p.name}
                  <small>{config.teams ? `Team ${teamForPlayer(config, i) + 1} · ` : ""}{rate(config, match, i)}</small>
                </th>
                <td>{game.view(match.data, teamForPlayer(config, i), ctx).main}</td>
                <td>{match.tally[i].darts}</td>
                <td>{match.tally[i].highTurn}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <div class="row">
          <button onClick={onUndo}>↶ Undo</button>
          <button onClick={onRematch}>Rematch</button>
          <button class="primary" onClick={onDone}>
            Done
          </button>
        </div>
      </div>
    </div>
  );
}
