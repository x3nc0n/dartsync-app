import { describe, expect, it } from "vitest";
import { replay } from "../src/core/match";
import { BUTTON, DBL_BULL, MISS, double, triple } from "../src/core/segments";
import * as valid from "../server/validate";
import { NEXT, type MatchEvent } from "../src/core/types";
import { decodeHit } from "../src/services/ble";
import { Store, type KeyValue } from "../src/services/store";
import { config } from "./helpers";

function memory(limit = Infinity): KeyValue {
  const data = new Map<string, string>();
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => {
      if (v.length > limit) throw new Error("QuotaExceededError");
      data.set(k, v);
    },
    removeItem: (k) => void data.delete(k),
  };
}

function finished(store: Store) {
  const profile = store.addProfile("Ann", "#fff", "🎯");
  const c = config("x01", { start: 301 });
  c.players[0].id = profile.id;
  const T20 = triple(20);
  const events: MatchEvent[] = [T20, T20, T20, NEXT, MISS, NEXT, T20, triple(19), double(2)];
  return { c, match: replay(c, events), events, profile };
}

describe("Store", () => {
  it("records lifetime stats and history once", () => {
    const store = new Store(memory());
    const { c, match, events } = finished(store);
    expect(store.record(c, match, events)).toBe(true);
    expect(store.record(c, match, events)).toBe(false);
    expect(store.history()).toHaveLength(1);
    expect(store.profiles()[0].stats).toMatchObject({ games: 1, wins: 1, x01Darts: 6, x01Score: 301, bestCheckout: 121, ton80: 1 });
  });

  it("round-trips a backup and rejects other files", () => {
    const store = new Store(memory());
    const { c, match, events } = finished(store);
    store.record(c, match, events);
    const copy = new Store(memory());
    copy.restore(JSON.stringify(store.backup()));
    expect(copy.profiles()).toEqual(store.profiles());
    expect(copy.history()).toEqual(store.history());
    expect(() => copy.restore('{"app":"other"}')).toThrow("Not a DartSync backup");
    expect(copy.profiles()).toHaveLength(1);
  });

  it("converts data saved with the old segment numbers", () => {
    const kv = memory();
    const store = new Store(kv);
    // Old 79 was D20; 220 is D20 and 216 is D16 under the current numbering.
    kv.setItem("dartsync.profiles", JSON.stringify([{ id: "a", stats: { hits: { 79: 2, 220: 1, 216: 4, 81: 3 } } }]));
    expect(store.profiles()[0].stats.hits).toEqual({ [double(20)]: 3, [double(16)]: 4, [DBL_BULL]: 3 });
    store.saveCurrent({ config: config("x01"), events: [1, 82, NEXT, 84] });
    expect(store.current()?.events).toEqual([triple(1), MISS, NEXT, BUTTON]);
    expect(valid.events([1, 82, NEXT, 84, double(16)])).toEqual([triple(1), MISS, NEXT, BUTTON, double(16)]);
    expect(() => valid.events([99])).toThrow("Invalid event");
  });

  it("reports a full device instead of throwing", () => {
    const store = new Store(memory(10));
    expect(store.saveCurrent({ config: config("x01"), events: [] })).toBe(false);
  });
});

describe("board protocol", () => {
  const decode = (text: string) => decodeHit(new TextEncoder().encode(text));

  it("decodes segment notifications", () => {
    expect(decode("2.4@")).toBe(triple(1));
    expect(decode("3.4@")).toBe(triple(20));
    expect(decode("4.0@")).toBe(DBL_BULL);
    expect(decode("BTN@")).toBe(BUTTON);
    expect(decode("??")).toBe(MISS);
  });
});
