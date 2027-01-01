import { describe, expect, it } from "vitest";
import { checkout } from "../src/core/games/x01";
import { GAMES, getGame } from "../src/core/games";
import { ORDER, TOUCH, botThrow, centreOf, segmentAt } from "../src/core/geometry";
import { context, replay, teamCount, teamForPlayer } from "../src/core/match";
import { BUTTON, DBL_BULL, MISS, allOf, double, innerSingle, segment, single, triple } from "../src/core/segments";
import { NEXT, type MatchConfig, type MatchEvent } from "../src/core/types";
import { config } from "./helpers";

const view = (c: MatchConfig, events: MatchEvent[], player: number) => {
  const state = replay(c, events);
  return getGame(c.gameId).view(state.data, player, context(c, state)).main;
};

const T20 = triple(20);

describe("01", () => {
  const c = config("x01", { start: 301, out: "double" });
  // P0 reaches 121, P1 just misses.
  const toOneTwentyOne: MatchEvent[] = [T20, T20, T20, NEXT, MISS, NEXT];

  it("restores the whole turn after a bust", () => {
    const events = [...toOneTwentyOne, single(20), T20, T20];
    const state = replay(c, events);
    expect(state.turn.bust).toBe(true);
    expect(view(c, events, 0)).toBe("121");
    expect(state.tally[0]).toMatchObject({ score: 180, ton80: 1, busts: 1 });
  });

  it("lets straight out leave 1", () => {
    const events = [...toOneTwentyOne, T20, T20, NEXT, NEXT];
    const straight = config("x01", { start: 301, out: "straight" });
    expect(view(straight, events, 0)).toBe("1");
    expect(replay(straight, [...events, single(1)]).winners).toEqual([0]);
    expect(view(c, events, 0)).toBe("121");
  });

  it("requires a double to finish on double out", () => {
    const events = [...toOneTwentyOne, T20, single(11), NEXT, NEXT];
    expect(view(c, events, 0)).toBe("50");
    expect(replay(c, [...events, DBL_BULL]).winners).toEqual([0]);
  });

  it("finishes on any segment unless a stricter rule is chosen", () => {
    const events = [...toOneTwentyOne, T20, single(11), NEXT, NEXT, T20]; // P0 needs 50 and throws 60
    const open = config("x01", { start: 301 });
    expect(view(open, events, 0)).toBe("50");
    expect(replay(open, [...events.slice(0, -1), single(17), single(17), single(16)]).winners).toEqual([0]);
  });

  it("ignores darts after three until Next, and treats the board button as Next", () => {
    const state = replay(c, [T20, T20, T20, T20, BUTTON, single(1)]);
    expect(state.player).toBe(1);
    expect(state.tally.map((t) => t.darts)).toEqual([3, 1]);
  });

  it("decides on score when the round limit is reached, allowing draws", () => {
    const short = config("x01", { start: 501, rounds: 10 });
    const events: MatchEvent[] = [];
    for (let i = 0; i < 20; i++) events.push(single(1), NEXT);
    expect(replay(short, events).winners).toEqual([0, 1]);
  });

  it("finds checkout routes", () => {
    expect(checkout(170, 3, "double")?.map((id) => segment(id).name)).toEqual(["T20", "T20", "D-BULL"]);
    expect(checkout(169, 3, "double")).toBeUndefined();
    expect(checkout(40, 1, "double")).toEqual([double(20)]);
  });

  it("shares game state across manually assigned teammates while rotating the thrower", () => {
    const teams = { ...config("x01", { start: 301 }, 3), teams: [0, 1, 0] };
    const state = replay(teams, [T20, NEXT, MISS, NEXT]);
    expect([state.player, state.round]).toEqual([2, 2]);
    expect(state.tally.map((t) => t.darts)).toEqual([1, 1, 0]);
    expect(teamCount(teams)).toBe(2);
    const shuffled = { ...teams, players: [teams.players[1], teams.players[0], teams.players[2]], teams: [1, 0, 0] };
    expect(teamForPlayer(shuffled, 0)).toBe(1);
    expect(getGame("x01").view(state.data, teamForPlayer(teams, 2), context(teams, state)).main).toBe("241");
    const shared = replay(teams, [T20, NEXT, MISS, NEXT, single(1)]);
    expect(getGame("x01").view(shared.data, teamForPlayer(teams, 0), context(teams, shared)).main).toBe("240");
  });

  it("reports the winning team rather than only the last teammate", () => {
    const teams = { ...config("x01", { start: 40 }, 3), teams: [0, 1, 0] };
    expect(replay(teams, [double(20)]).winners).toEqual([0]);
  });
});

describe("cricket", () => {
  const c = config("cricket");

  it("counts scoring hits towards marks per round", () => {
    const state = replay(c, [T20, T20, NEXT]);
    expect(state.tally[0].marks).toBe(6);
    expect(view(c, [T20, T20], 0)).toBe("60");
  });

  it("gives cut throat points to open opponents", () => {
    const cut = config("cricket", { mode: "cutthroat" });
    expect([view(cut, [T20, T20], 0), view(cut, [T20, T20], 1)]).toEqual(["0", "60"]);
  });

  it("wins once everything is closed with the lead", () => {
    const nines: MatchEvent[] = [T20, triple(19), triple(18), NEXT, NEXT, triple(17), triple(16), triple(15), NEXT, NEXT, DBL_BULL];
    expect(replay(c, nines).winners).toBeNull();
    expect(replay(c, [...nines, single(25)]).winners).toEqual([0]);
  });
});

describe("party and practice games", () => {
  it("Count Up totals darts", () => {
    expect(view(config("countup"), [T20, DBL_BULL, single(5)], 0)).toBe("115");
  });

  it("Gotcha resets a matched rival", () => {
    const events: MatchEvent[] = [T20, NEXT, T20];
    expect(view(config("gotcha"), events, 0)).toBe("0");
    expect(view(config("gotcha"), events, 1)).toBe("60");
  });

  it("Killer arms on the double and eliminates rivals", () => {
    const c = config("killer");
    const { number } = replay(c, []).data as { number: number[] };
    expect(new Set(number).size).toBe(2);
    const events = [double(number[0]), triple(number[1])];
    expect(replay(c, events).winners).toEqual([0]);
  });

  it("Shanghai wins on single, double and triple of the round", () => {
    expect(replay(config("shanghai"), [single(1), double(1), triple(1)]).winners).toEqual([0]);
  });

  it("Baseball counts runs on the inning number", () => {
    expect(view(config("baseball"), [triple(1), T20, double(1)], 0)).toBe("5");
  });

  it("Halve It halves a turn with no hits", () => {
    expect(view(config("halveit"), [MISS, MISS, MISS], 0)).toBe("20");
  });

  it("Round the Clock advances in order", () => {
    const events = [single(1), single(3), single(2)];
    expect(view(config("clock"), events, 0)).toBe("3");
  });

  it("Bob's 27 subtracts the double when missed", () => {
    expect(view(config("bobs27"), [MISS, MISS, MISS], 0)).toBe("25");
  });

  it("every game can be played to a result by the computer", () => {
    let seed = 7;
    const random = () => (seed = (seed * 48271) % 2147483647) / 2147483647;
    for (const game of GAMES) {
      const c = config(game.id);
      const events: MatchEvent[] = [];
      let state = replay(c, events);
      while (!state.winners && events.length < 2000) {
        events.push(state.turnOver ? NEXT : botThrow(game.aim(state.data, context(c, state)), 3, random));
        state = replay(c, events);
      }
      expect(state.winners, game.id).not.toBeNull();
    }
  }, 30000);

  it("supports shared team progress in every registered game", () => {
    let seed = 7;
    const random = () => (seed = (seed * 48271) % 2147483647) / 2147483647;
    for (const game of GAMES) {
      const c = { ...config(game.id, {}, 3), teams: [0, 1, 0] };
      const events: MatchEvent[] = [];
      let state = replay(c, events);
      while (!state.winners && events.length < 5000) {
        events.push(state.turnOver ? NEXT : botThrow(game.aim(state.data, context(c, state)), 3, random));
        state = replay(c, events);
      }
      expect(state.winners, `${game.id} in team mode`).not.toBeNull();
    }
  }, 30000);
});

describe("geometry", () => {
  it("maps every segment centre back to itself on real and touch boards", () => {
    for (const id of ORDER.flatMap(allOf)) {
      expect(segmentAt(...centreOf(id)), segment(id).name).toBe(id);
      expect(segmentAt(...centreOf(id, TOUCH), TOUCH), segment(id).name).toBe(id);
    }
    expect(segmentAt(0, 0)).toBe(DBL_BULL);
    expect(segmentAt(0, -1.2)).toBe(MISS);
    expect(segmentAt(0, -0.3)).toBe(innerSingle(20));
  });
});
