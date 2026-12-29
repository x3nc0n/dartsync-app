import type { ComponentChildren } from "preact";
import { useEffect, useReducer, useState } from "preact/hooks";
import { board } from "../services/ble";
import { Store, type KeyValue } from "../services/store";
import { Sync } from "../services/sync";

const memory = new Map<string, string>();
const fallback: KeyValue = {
  getItem: (k) => memory.get(k) ?? null,
  setItem: (k, v) => void memory.set(k, v),
  removeItem: (k) => void memory.delete(k),
};

function storage(): KeyValue {
  try {
    return window.localStorage ?? fallback;
  } catch {
    return fallback;
  }
}

export const store = new Store(storage());
export const sync = new Sync(store);

/** Redraw when the venue server updates players or history. */
export function useSync() {
  const refresh = useRefresh();
  useEffect(() => sync.subscribe(refresh), []);
  return sync.status;
}

export const COLORS = ["#ff5a5f", "#2ec4b6", "#ffb703", "#9b5de5", "#00bbf9", "#f15bb5", "#80ed99", "#fb5607"];
export const AVATARS = ["🎯", "🦊", "🐙", "🦁", "🐼", "🦉", "🐸", "🦄", "🐯", "🐳", "👽", "🤖", "🔥", "⚡", "🍕", "🚀"];

export const pick = <T,>(list: T[], index: number) => list[index % list.length];

export const useRefresh = () => useReducer((n: number) => n + 1, 0)[1] as unknown as () => void;

export const go = (path: string) => {
  location.hash = path;
};

export function useRoute(): string[] {
  const [hash, setHash] = useState(location.hash);
  useEffect(() => {
    const update = () => setHash(location.hash);
    addEventListener("hashchange", update);
    return () => removeEventListener("hashchange", update);
  }, []);
  return hash.replace(/^#\/?/, "").split("/");
}

export function useBoardState() {
  const refresh = useRefresh();
  useEffect(() => board.subscribe(refresh), []);
  return board.state;
}

export function Avatar({ player, size = "md" }: { player: { avatar: string; color: string }; size?: "sm" | "md" | "lg" }) {
  return (
    <span class={`avatar ${size}`} style={{ "--c": player.color }} aria-hidden="true">
      {player.avatar}
    </span>
  );
}

const LINK_LABEL = {
  unsupported: "No Bluetooth",
  disconnected: "Connect board",
  connecting: "Connecting…",
  connected: "Board ready",
  reconnecting: "Reconnecting…",
} as const;

export function BoardButton() {
  const state = useBoardState();
  return (
    <button
      class={`link ${state}`}
      title={board.error || LINK_LABEL[state]}
      onClick={() => (state === "disconnected" ? board.connect() : go("/settings"))}
    >
      <span class="dot" />
      {LINK_LABEL[state]}
    </button>
  );
}

export function TopBar({ title, back = "/", children }: { title: string; back?: string | null; children?: ComponentChildren }) {
  return (
    <header class="topbar">
      {back !== null && (
        <button class="icon" aria-label="Back" onClick={() => go(back)}>
          ‹
        </button>
      )}
      <h1>{title}</h1>
      <div class="spacer" />
      {children}
      <BoardButton />
    </header>
  );
}

export function Segmented<T extends string | number>({ value, choices, onChange }: { value: T; choices: { value: T; label: string }[]; onChange: (v: T) => void }) {
  return (
    <div class="segmented" role="radiogroup">
      {choices.map((c) => (
        <button key={c.value} role="radio" aria-checked={c.value === value} class={c.value === value ? "on" : ""} onClick={() => onChange(c.value)}>
          {c.label}
        </button>
      ))}
    </div>
  );
}

export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ComponentChildren }) {
  return (
    <div class="scrim" onClick={(e) => e.target === e.currentTarget && onClose()}>
      <div class="modal" role="dialog" aria-label={title}>
        <div class="modal-head">
          <h2>{title}</h2>
          <button class="icon" aria-label="Close" onClick={onClose}>
            ✕
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}
