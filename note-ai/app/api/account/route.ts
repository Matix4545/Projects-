import { z } from "zod";
import { checkPassword, endSession, requireUser } from "@/lib/auth";
import { stripe } from "@/lib/billing";
import { one, query } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";

export const DELETE = handle(async (req) => {
  const user = await requireUser();
  const { password } = await body(req, z.object({ password: z.string().max(200) }));
  const row = await one<{ password_hash: string }>("select password_hash from sidenote.users where id = $1", [user.id]);
  if (!(await checkPassword(password, row?.password_hash))) throw new HttpError(403, "That password isn't right.");
  // Stop the payments first. If that fails, keep the account so the person can still manage them.
  if (user.stripe_subscription && !["canceled", "incomplete_expired"].includes(user.plan_status ?? "")) {
    try {
      await stripe().subscriptions.cancel(user.stripe_subscription);
    } catch (e) {
      if ((e as { code?: string }).code !== "resource_missing") { // missing means it had already ended
        console.error("Couldn't cancel the subscription:", e);
        throw new HttpError(502, "We couldn't cancel your Plus plan, so nothing was deleted. Try again in a minute.");
      }
    }
  }
  await endSession();
  await query("delete from sidenote.users where id = $1", [user.id]); // notes, media and sessions go with it
  return Response.json({ ok: true });
});

export const PATCH = handle(async (req) => {
  const user = await requireUser();
  const { style } = await body(req, z.object({ style: z.enum(["outline", "detailed", "cornell", "simple"]) }));
  await query("update sidenote.users set prefs = prefs || $2::jsonb where id = $1", [user.id, JSON.stringify({ style })]);
  return Response.json({ ok: true });
});
