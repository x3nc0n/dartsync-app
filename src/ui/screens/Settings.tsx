import { useState } from "preact/hooks";
import { board } from "../../services/ble";
import { configureSound, play, say } from "../../services/sound";
import { HISTORY_LIMIT, type Settings as Values } from "../../services/store";
import { Segmented, TopBar, store, useBoardState, useRefresh } from "../common";

const ONOFF = [
  { value: "on", label: "On" },
  { value: "off", label: "Off" },
];

export function Settings() {
  const state = useBoardState();
  const refresh = useRefresh();
  const [settings, setSettings] = useState<Values>(() => store.settings());
  const [message, setMessage] = useState("");

  const change = (next: Partial<Values>) => {
    const merged = { ...settings, ...next };
    setSettings(merged);
    store.saveSettings(merged);
    configureSound(merged);
  };

  const exportData = () => {
    const url = URL.createObjectURL(new Blob([JSON.stringify(store.backup())], { type: "application/json" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `dartsync-backup-${new Date().toISOString().slice(0, 10)}.json`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  const importData = async (input: HTMLInputElement) => {
    const file = input.files?.[0];
    input.value = "";
    if (!file || !confirm("Replace all players and history with this backup?")) return;
    try {
      store.restore(await file.text());
      setMessage("Backup restored.");
    } catch (e) {
      setMessage(`Couldn't restore: ${(e as Error).message}`);
    }
    refresh();
  };

  return (
    <div class="screen">
      <TopBar title="Settings" />
      <main class="settings">
        <section class="panel">
          <h2>Dartboard</h2>
          {state === "unsupported" ? (
            <p>
              This browser has no Web Bluetooth. Use Chrome or Chromium and open the app from <code>localhost</code> or HTTPS. You can still
              score by tapping the on-screen board.
            </p>
          ) : (
            <>
              <p>Status: {state}. {board.error}</p>
              <div class="row">
                {state === "connected" || state === "reconnecting" ? (
                  <button onClick={() => board.disconnect()}>Disconnect</button>
                ) : (
                  <button class="primary" disabled={state === "connecting"} onClick={() => board.connect()}>
                    Connect Granboard
                  </button>
                )}
              </div>
            </>
          )}
        </section>

        <section class="panel">
          <h2>Sound</h2>
          <div class="option">
            <label>Effects</label>
            <Segmented value={settings.sound ? "on" : "off"} choices={ONOFF} onChange={(v) => change({ sound: v === "on" })} />
          </div>
          <div class="option">
            <label>Caller voice</label>
            <Segmented value={settings.voice ? "on" : "off"} choices={ONOFF} onChange={(v) => change({ voice: v === "on" })} />
          </div>
          <div class="option">
            <label for="volume">Volume</label>
            <input id="volume" type="range" min="0" max="1" step="0.1" value={settings.volume} onChange={(e) => change({ volume: Number(e.currentTarget.value) })} />
          </div>
          <button
            onClick={() => {
              play("bull");
              say("One hundred and eighty");
            }}
          >
            Test sound
          </button>
        </section>

        <section class="panel">
          <h2>Your data</h2>
          <p>
            Stored only on this device: {(store.usage() / 1024).toFixed(1)} KB for {store.profiles().length} players and {store.history().length} of{" "}
            {HISTORY_LIMIT} saved games. Lifetime stats are kept even after old games drop off.
          </p>
          <div class="row">
            <button onClick={exportData}>Export backup</button>
            <label class="button">
              Import backup
              <input type="file" accept="application/json,.json" hidden onChange={(e) => importData(e.currentTarget)} />
            </label>
            <button
              class="danger"
              onClick={() => {
                if (confirm("Clear game history and reset every player's stats?")) {
                  store.clearHistory();
                  refresh();
                }
              }}
            >
              Reset stats
            </button>
          </div>
          <p role="status">{message}</p>
        </section>

        <section class="panel">
          <h2>Screen</h2>
          <button
            onClick={() => (document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen()).catch(() => {})}
          >
            Toggle full screen
          </button>
        </section>
      </main>
    </div>
  );
}
