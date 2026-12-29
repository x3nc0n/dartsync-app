import type { GameDef } from "../types";
import { cricket } from "./cricket";
import { baseball, bobs27, clock, countUp, gotcha, halveIt, killer, shanghai } from "./party";
import { x01 } from "./x01";

export const GAMES = [x01, cricket, countUp, gotcha, killer, shanghai, baseball, halveIt, clock, bobs27] as unknown as GameDef<unknown>[];

export function getGame(id: string): GameDef<unknown> {
  const game = GAMES.find((g) => g.id === id);
  if (!game) throw new Error(`Unknown game: ${id}`);
  return game;
}

export const defaultOptions = (game: GameDef<unknown>) =>
  Object.fromEntries(game.options.map((o) => [o.key, o.default]));
