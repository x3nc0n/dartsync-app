/** Keeps this device in step with an optional venue server. Everything still works without one. */
import type { SavedMatch, ServerLink, Store } from "./store";

export type SyncStatus = "off" | "syncing" | "ok" | "offline" | "unauthorised";

const INTERVAL = 30_000;
/** Keeps a long backlog from exceeding the server's request limit. */
const BATCH = 200;

export function normaliseUrl(text: string): string {
  const value = text.trim().replace(/\/+$/, "");
  if (!value) return "";
  return /^https?:\/\//i.test(value) ? value : `http://${value}`;
}

export class Sync {
  status: SyncStatus = "off";
  private listeners = new Set<() => void>();
  private busy: Promise<void> | null = null;
  private live: { match: SavedMatch | null; boardConnected: boolean } = { match: null, boardConnected: false };
  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor(
    private store: Store,
    private fetcher: typeof fetch = (...args) => fetch(...args),
  ) {
    store.onQueued = () => void this.now();
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener);
    return () => void this.listeners.delete(listener);
  }

  private set(status: SyncStatus) {
    this.status = status;
    this.listeners.forEach((l) => l());
  }

  start() {
    if (this.timer !== undefined) return;
    const tick = () => {
      void this.now().then(() => this.report());
      this.timer = setTimeout(tick, INTERVAL);
    };
    tick();
  }

  private async call(server: ServerLink | { url: string }, method: string, path: string, body: unknown): Promise<Response> {
    return this.fetcher(`${server.url}/api/v1/${path}`, {
      method,
      headers: { "Content-Type": "application/json", ...("token" in server ? { Authorization: `Bearer ${server.token}` } : {}) },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(15_000),
    });
  }

  /** Join a venue using the code shown on the server's dashboard. Throws with a readable message. */
  async pair(address: string, code: string, name: string) {
    const url = normaliseUrl(address);
    let response: Response;
    try {
      response = await this.call({ url }, "POST", "pair", { code: code.trim(), name: name.trim(), platform: "web" });
    } catch {
      throw new Error("Couldn't reach the server. Check the address.");
    }
    const reply = (await response.json().catch(() => ({}))) as { token?: string; board?: string; venue?: string; error?: string };
    if (!response.ok || !reply.token || !reply.venue) throw new Error(reply.error ?? "That doesn't look like a DartSync server");
    this.store.link({ url, token: reply.token, board: reply.board ?? name, venue: reply.venue });
    await this.now();
  }

  unpair() {
    this.store.unlink();
    this.set("off");
  }

  /** Send queued changes and fetch the venue's players and history. */
  now(): Promise<void> {
    this.busy ??= this.push().finally(() => (this.busy = null));
    return this.busy;
  }

  private async push() {
    for (;;) {
      const server = this.store.server();
      if (!server) return this.set("off");
      const ops = this.store.outbox().slice(0, BATCH);
      this.set("syncing");
      try {
        const response = await this.call(server, "POST", "sync", { ops });
        if (response.status === 401) return this.set("unauthorised");
        if (!response.ok) return this.set("offline");
        const reply = await response.json();
        if (this.store.server()?.token !== server.token) return;
        if (this.store.applySync(ops.length, reply.players, reply.history)) return this.set("ok");
      } catch {
        return this.set("offline");
      }
    }
  }

  /** Tell the venue what is on this board right now. */
  report(change?: Partial<Sync["live"]>) {
    if (change) this.live = { ...this.live, ...change };
    const server = this.store.server();
    if (!server) return;
    // A missed update is replaced by the next one, so failures are ignored.
    void this.call(server, "PUT", "live", this.live).catch(() => {});
  }
}
