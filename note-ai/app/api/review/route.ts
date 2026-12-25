import { z } from "zod";
import { requireUser } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";
import { getStreak } from "@/lib/notes";
import { nextInterval } from "@/lib/review";

const Input = z.object({ card: z.uuid(), knew: z.boolean(), day: z.iso.date() });

export const POST = handle(async (req) => {
  const user = await requireUser();
  const { card: id, knew, day } = await body(req, Input);
  // The person's own date decides which day this counts for; it can only differ from ours by one.
  if (Math.abs(Date.parse(day) - Date.now()) > 2 * 86400_000) throw new HttpError(400, "Check the date on this device.");
  const card = await one<{ interval_days: number; due: boolean }>(
    `select c.interval_days, c.due_at <= now() as due from sidenote.cards c join sidenote.notes n on n.id = c.note_id
     where c.id = $1 and n.user_id = $2 and n.deleted_at is null`,
    [id, user.id],
  );
  if (!card) throw new HttpError(404, "That card was replaced or deleted.");
  // Practising ahead of time doesn't push a card further away.
  const days = !knew ? 0 : card.due ? nextInterval(card.interval_days) : card.interval_days;
  if (!knew || card.due) {
    // Slightly early, so a card reviewed at 9:00 is ready at 9:00 again and not at 9:05.
    await query("update sidenote.cards set interval_days = $2, due_at = now() + case when $2 = 0 then interval '0' else make_interval(days => $2) - interval '4 hours' end where id = $1", [id, days]);
  }
  await query(
    "insert into sidenote.review_days (user_id, day, count) values ($1, $2, 1) on conflict (user_id, day) do update set count = sidenote.review_days.count + 1",
    [user.id, day],
  );
  return Response.json({ days, cleared: knew && card.due, streak: await getStreak(user.id, day) });
});
