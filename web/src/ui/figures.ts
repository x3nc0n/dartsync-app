import { segment } from "../core/segments";
import { average, mpr, ppd, ppg, winRate, type Profile } from "../services/store";

export const percent = (v: number) => `${Math.round(v * 100)}%`;

function favourite(p: Profile) {
  const [top] = Object.entries(p.stats.hits).sort((a, b) => b[1] - a[1]);
  return top ? segment(Number(top[0])).name : "–";
}

/** The stats shown for one player, on a board and on the venue dashboard. */
export function figures(profile: Profile): [string, string][] {
  const s = profile.stats;
  return [
    ["Games", String(s.games)],
    ["Wins", `${s.wins} (${percent(winRate(s))})`],
    ["Best streak", String(s.bestStreak)],
    ["01 average (PPR)", s.x01Darts ? average(s).toFixed(1) : "–"],
    ["01 per dart (PPD)", s.x01Darts ? ppd(s).toFixed(2) : "–"],
    ["Count Up (PPG)", s.countUpGames ? ppg(s).toFixed(1) : "–"],
    ["Best 01 turn", s.highTurn ? String(s.highTurn) : "–"],
    ["Best checkout", s.bestCheckout ? String(s.bestCheckout) : "–"],
    ["100+ / 140+ / 180", `${s.ton} / ${s.ton40} / ${s.ton80}`],
    ["Cricket MPR", s.cricketTurns ? mpr(s).toFixed(2) : "–"],
    ["Darts thrown", String(s.darts)],
    ["Favourite", favourite(profile)],
  ];
}
