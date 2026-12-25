import { timingSafeEqual } from "node:crypto";
import { query } from "@/lib/db";
import { handle, HttpError } from "@/lib/http";
import { DUE } from "@/lib/notes";
import { notify } from "@/lib/push";

export const maxDuration = 300;

function hourIn(tz: string | null) {
  try {
    return Number(new Intl.DateTimeFormat("en", { hour: "numeric", hourCycle: "h23", timeZone: tz ?? "UTC" }).format());
  } catch {
    return 12;
  }
}

/** Runs twice a day (see vercel.json), so every timezone gets one run in the daytime. Each person hears from it once at most: reminders, and clearing out deleted notes. */
export const GET = handle(async (req) => {
  const want = Buffer.from(`Bearer ${process.env.CRON_SECRET}`);
  const got = Buffer.from(req.headers.get("authorization") ?? "");
  if (!process.env.CRON_SECRET || got.length !== want.length || !timingSafeEqual(got, want)) throw new HttpError(401, "Not allowed.");

  await query("delete from sidenote.notes where deleted_at < now() - interval '7 days'");
  await query("delete from sidenote.sessions where expires_at < now()");

  const users = await query<{ id: string; tz: string | null; trial_soon: boolean; reviewed: boolean }>(
    `select id, tz,
       plan_status = 'trialing' and plan_ends is null and not trial_reminded and trial_end < now() + interval '60 hours' as trial_soon,
       coalesce(reminded_on = current_date, false)
         or exists (select 1 from sidenote.review_days r where r.user_id = u.id and r.day >= (now() at time zone coalesce(u.tz, 'UTC'))::date) as reviewed
     from sidenote.users u where exists (select 1 from sidenote.push_subscriptions p where p.user_id = u.id)`,
  );
  let sent = 0;
  for (const user of users) {
    if (user.trial_soon) {
      await query("update sidenote.users set trial_reminded = true, reminded_on = current_date where id = $1", [user.id]);
      sent += await notify(user.id, { title: "Your trial ends in 2 days", body: "Keep Plus and do nothing, or cancel in a few taps. Your notes stay either way.", url: "/account", tag: "trial" });
      continue; // one notification a day is plenty
    }
    const hour = hourIn(user.tz);
    if (user.reviewed || hour < 8 || hour > 21) continue;
    const due = await query<{ front: string; title: string; n: number }>(`select c.front, n.title, count(*) over ()::int as n ${DUE} order by c.due_at limit 1`, [user.id]);
    if (!due.length) continue;
    await query("update sidenote.users set reminded_on = current_date where id = $1", [user.id]);
    // The question itself is the reminder: it can be answered before the app is even open.
    sent += await notify(user.id, { title: due[0].front, body: `From ${due[0].title}.${due[0].n > 1 ? ` ${due[0].n} cards are ready.` : ""}`, url: "/review", tag: "review" });
  }
  return Response.json({ sent });
});
