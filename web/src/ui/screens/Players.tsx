import { useState } from "preact/hooks";
import { GAMES } from "../../core/games";
import { average, mpr, winRate } from "../../services/store";
import { Board } from "../Board";
import { AVATARS, Avatar, COLORS, TopBar, go, pick, store, useRefresh } from "../common";
import { figures, percent } from "../figures";

export function Players() {
  const refresh = useRefresh();
  const profiles = store.profiles();
  const [name, setName] = useState("");

  const create = (e: Event) => {
    e.preventDefault();
    if (!name.trim()) return;
    store.addProfile(name.trim(), pick(COLORS, profiles.length), pick(AVATARS, profiles.length));
    setName("");
    refresh();
  };

  return (
    <div class="screen">
      <TopBar title="Players" />
      <main class="page">
        <form class="add" onSubmit={create}>
          <input value={name} maxLength={16} placeholder="New player name" aria-label="New player name" onInput={(e) => setName(e.currentTarget.value)} />
          <button type="submit" class="primary" disabled={!name.trim()}>
            Add player
          </button>
        </form>
        {profiles.length === 0 ? (
          <p class="empty">No saved players yet. Add one and every game they play builds their stats and dart heatmap.</p>
        ) : (
          <ul class="list">
            {profiles.map((p) => (
              <li key={p.id}>
                <button class="row-link" onClick={() => go(`/players/${p.id}`)}>
                  <Avatar player={p} />
                  <span class="grow">
                    <strong>{p.name}</strong>
                    <small>
                      {p.stats.games} games · {p.stats.contested ? `${percent(winRate(p.stats))} wins` : "no matches yet"}
                    </small>
                  </span>
                  <span class="figure">
                    {p.stats.x01Darts ? average(p.stats).toFixed(1) : "–"}
                    <small>01 avg</small>
                  </span>
                  <span class="figure">
                    {p.stats.cricketTurns ? mpr(p.stats).toFixed(2) : "–"}
                    <small>MPR</small>
                  </span>
                  <span aria-hidden="true">›</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </main>
    </div>
  );
}

export function PlayerDetail({ id }: { id: string }) {
  const refresh = useRefresh();
  const profile = store.profiles().find((p) => p.id === id);
  if (!profile) {
    return (
      <div class="screen">
        <TopBar title="Player not found" back="/players" />
      </div>
    );
  }
  const s = profile.stats;

  const update = (changes: Parameters<typeof store.updateProfile>[1]) => {
    store.updateProfile(id, changes);
    refresh();
  };

  return (
    <div class="screen">
      <TopBar title={profile.name} back="/players" />
      <main class="detail">
        <section class="heatmap">
          <Board heat={s.hits} />
          <p>{s.darts ? "Where your darts have landed" : "Play a game to build a heatmap"}</p>
        </section>
        <section>
          <dl class="figures">
            {figures(profile).map(([label, value]) => (
              <div key={label}>
                <dt>{label}</dt>
                <dd>{value}</dd>
              </div>
            ))}
          </dl>
          {Object.keys(s.byGame).length > 0 && (
            <ul class="by-game">
              {GAMES.filter((g) => s.byGame[g.id]).map((g) => (
                <li key={g.id}>
                  <span class="swatch" style={{ "--c": g.accent }} />
                  {g.name}
                  <span>
                    {s.byGame[g.id].games} played, {s.byGame[g.id].wins} won
                  </span>
                </li>
              ))}
            </ul>
          )}
          <details class="edit">
            <summary>Edit player</summary>
            <input
              value={profile.name}
              maxLength={16}
              aria-label="Player name"
              onChange={(e) => {
                const name = e.currentTarget.value.trim();
                if (name) update({ name });
              }}
            />
            <div class="swatches">
              {AVATARS.map((a) => (
                <button key={a} class={a === profile.avatar ? "on" : ""} aria-label={`Avatar ${a}`} onClick={() => update({ avatar: a })}>
                  {a}
                </button>
              ))}
            </div>
            <div class="swatches">
              {COLORS.map((c) => (
                <button key={c} class={`color ${c === profile.color ? "on" : ""}`} style={{ "--c": c }} aria-label={`Color ${c}`} onClick={() => update({ color: c })} />
              ))}
            </div>
            <button
              class="danger"
              onClick={() => {
                if (confirm(`Delete ${profile.name} and their stats?`)) {
                  store.deleteProfile(id);
                  go("/players");
                }
              }}
            >
              Delete player
            </button>
          </details>
        </section>
      </main>
    </div>
  );
}
