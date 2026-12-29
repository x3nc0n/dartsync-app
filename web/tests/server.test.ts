import type { AddressInfo } from "node:net";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { createServer } from "../server/app";
import { Venue } from "../server/venue";
import { replay } from "../src/core/match";
import { double, triple } from "../src/core/segments";
import { NEXT, type MatchEvent } from "../src/core/types";
import { Store, type KeyValue, type Profile } from "../src/services/store";
import { Sync } from "../src/services/sync";
import { config } from "./helpers";

function memory(): KeyValue {
  const data = new Map<string, string>();
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => void data.set(k, v),
    removeItem: (k) => void data.delete(k),
  };
}

let venue: Venue;
let server: ReturnType<typeof createServer>;
let url: string;
let games = 0;

beforeEach(async () => {
  venue = new Venue(":memory:");
  server = createServer({ venue, name: "Test Arms", password: "secret" });
  await new Promise<void>((done) => server.listen(0, "127.0.0.1", done));
  url = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
});

afterEach(async () => {
  server.closeAllConnections();
  await new Promise((done) => server.close(done));
  venue.close();
});

async function paired(store = new Store(memory())) {
  const sync = new Sync(store);
  await sync.pair(url, venue.pairingCode().code, "Oche 1");
  return { store, sync };
}

/** A finished 301 that the player wins with a 121 checkout. */
function play(store: Store, player: Profile) {
  const c = config("x01", { start: 301 });
  c.startedAt += ++games;
  c.players[0] = { ...c.players[0], id: player.id, name: player.name };
  const T20 = triple(20);
  const events: MatchEvent[] = [T20, T20, T20, NEXT, NEXT, T20, triple(19), double(2)];
  store.record(c, replay(c, events), events);
}

async function admin(path: string, method = "GET", body?: unknown) {
  const login = await fetch(`${url}/api/v1/admin/login`, { method: "POST", body: JSON.stringify({ password: "secret" }) });
  const { token } = (await login.json()) as { token: string };
  const response = await fetch(`${url}/api/v1/admin/${path}`, {
    method,
    headers: { Authorization: `Bearer ${token}` },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  expect(response.status).toBe(200);
  return response.json();
}

describe("venue server", () => {
  it("shares players, stats and history between boards, counting each match once", async () => {
    const first = new Store(memory());
    const ann = first.addProfile("Ann", "#fff", "🎯");
    play(first, ann); // before pairing: arrives as part of Ann's starting stats and history
    const a = await paired(first);
    play(a.store, ann);
    await a.sync.now();
    const b = await paired();
    play(b.store, ann);
    await b.sync.now();
    await a.sync.pair(url, venue.pairingCode().code, "Oche 1");

    for (const store of [a.store, b.store]) expect(store.outbox()).toEqual([]);
    await a.sync.now();
    expect(venue.players()[0].stats).toMatchObject({ games: 3, x01Score: 903, bestCheckout: 121, ton80: 3 });
    expect(a.store.profiles()).toEqual(venue.players());
    expect(a.store.history()).toHaveLength(3);
    expect(venue.players(Date.now() + 60_000)[0].stats.games).toBe(0);
  });

  it("sends renames, merges and deletions to boards", async () => {
    const a = await paired();
    const dad = a.store.addProfile("Dad", "#fff", "🎯");
    const pa = a.store.addProfile("Pa", "#000", "🎯");
    play(a.store, dad);
    play(a.store, pa);
    await a.sync.now();

    await admin(`players/${pa.id}/merge`, "POST", { into: dad.id });
    await admin(`players/${dad.id}`, "POST", { name: "Father" });
    await a.sync.pair(url, venue.pairingCode().code, "Oche 1");
    expect(a.store.profiles()).toMatchObject([{ id: dad.id, name: "Father", stats: { games: 2 } }]);
    expect(a.store.history().flatMap((h) => h.players.map((p) => p.id))).not.toContain(pa.id);

    await admin(`players/${dad.id}`, "DELETE");
    await a.sync.now();
    expect(a.store.profiles()).toEqual([]);
  });

  it("keeps games queued while the server is unreachable", async () => {
    const a = await paired();
    const link = a.store.server()!;
    a.store.link({ ...link, url: "http://127.0.0.1:9" });
    const ann = a.store.addProfile("Ann", "#fff", "🎯");
    play(a.store, ann);
    await a.sync.now();
    expect(a.sync.status).toBe("offline");

    a.store.link(link);
    await a.sync.now();
    expect(a.sync.status).toBe("ok");
    expect(venue.players()[0].stats.games).toBe(1);
  });

  it("requires a single-use code, a board token and the admin password", async () => {
    const { code } = venue.pairingCode();
    await new Sync(new Store(memory())).pair(url, code, "Oche 1");
    await expect(new Sync(new Store(memory())).pair(url, code, "Oche 2")).rejects.toThrow("wrong or has expired");

    const post = (path: string, body: unknown) => fetch(`${url}/api/v1/${path}`, { method: "POST", body: JSON.stringify(body) });
    expect((await post("sync", { ops: [] })).status).toBe(401);
    expect((await fetch(`${url}/api/v1/admin/export`)).status).toBe(401);
    for (let i = 0; i < 9; i++) expect((await post("admin/login", { password: "guess" })).status).toBe(403);
    expect((await post("admin/login", { password: "secret" })).status).toBe(429);
  });

  it("resets games and stats on the venue and its boards", async () => {
    const a = await paired();
    const ann = a.store.addProfile("Ann", "#fff", "🎯");
    play(a.store, ann);
    await a.sync.now();

    await admin("reset", "POST");
    await a.sync.now();
    expect(a.store.profiles()).toMatchObject([{ name: "Ann", stats: { games: 0 } }]);
    expect(a.store.history()).toEqual([]);
  });

  it("skips damaged changes without blocking the others", () => {
    const player = { id: "p1", name: "Ann", color: "#fff", avatar: "🎯", createdAt: 1, stats: {} };
    expect(venue.apply(null, [{ type: "match", config: { gameId: "nope" } }, { type: "player", player }])).toBe(1);
    expect(venue.players()).toMatchObject([{ name: "Ann", stats: { games: 0 } }]);
  });
});
