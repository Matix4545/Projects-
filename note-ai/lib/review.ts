const STEPS = [1, 3, 7, 16, 35, 90];

/** Days until a known card comes back. */
export const nextInterval = (days: number) => STEPS.find((s) => s > days) ?? 90;

const shift = (day: string, by: number) => new Date(Date.parse(day) + by * 86400_000).toISOString().slice(0, 10);

/** Days in a row with a review, counting back from today, or from yesterday if today is still open. */
export function streak(days: string[], today: string) {
  const done = new Set(days);
  let day = done.has(today) ? today : shift(today, -1);
  let n = 0;
  for (; done.has(day); day = shift(day, -1)) n++;
  return n;
}

export type Session = { known: number; recovered: number; longest: number; streak: number };

/** True things worth saying after a review. One is picked at random, so it doesn't go stale. */
export function winLines({ known, recovered, longest, streak }: Session): string[] {
  const lines = [];
  if (recovered) lines.push(`You got ${recovered === 1 ? "a card" : `${recovered} cards`} right that you missed a moment ago. That's the part that sticks.`);
  if (longest >= 7) lines.push(`One card won't come back for ${longest} days. You've got that one.`);
  if (streak > 1) lines.push(`${streak} days in a row now.`);
  if (known > 1) lines.push(`${known} ideas you can now explain without looking.`);
  return lines.length ? lines : ["One card a day is enough to keep things from fading."];
}
