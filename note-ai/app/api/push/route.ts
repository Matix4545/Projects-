import { z } from "zod";
import { requireUser } from "@/lib/auth";
import { query } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";
import { allowedEndpoint } from "@/lib/push";

const Input = z.object({
  endpoint: z.string().max(2000),
  keys: z.object({ p256dh: z.string().max(200), auth: z.string().max(100) }),
  tz: z.string().max(60),
});

export const POST = handle(async (req) => {
  const user = await requireUser();
  const { endpoint, keys, tz } = await body(req, Input);
  if (!allowedEndpoint(endpoint)) throw new HttpError(400, "This browser's notification service isn't supported.");
  await query(
    "insert into sidenote.push_subscriptions (endpoint, user_id, keys) values ($1, $2, $3) on conflict (endpoint) do update set user_id = excluded.user_id, keys = excluded.keys",
    [endpoint, user.id, JSON.stringify(keys)],
  );
  await query("update sidenote.users set tz = $2 where id = $1", [user.id, tz]);
  return Response.json({ ok: true });
});

export const DELETE = handle(async (req) => {
  const user = await requireUser();
  const { endpoint } = await body(req, z.object({ endpoint: z.string().max(2000) }));
  await query("delete from sidenote.push_subscriptions where endpoint = $1 and user_id = $2", [endpoint, user.id]);
  return Response.json({ ok: true });
});
