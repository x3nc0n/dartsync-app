import { defaultOptions, getGame } from "../src/core/games";
import type { MatchConfig, Options } from "../src/core/types";

export function config(gameId: string, options: Options = {}, players = 2): MatchConfig {
  return {
    gameId,
    options: { ...defaultOptions(getGame(gameId)), ...options },
    players: Array.from({ length: players }, (_, i) => ({ id: `p${i}`, name: `P${i}`, color: "#fff", avatar: "🎯" })),
    seed: 42,
    startedAt: 1000,
  };
}
