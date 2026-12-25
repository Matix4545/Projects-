import { z } from "zod";
import { checkPassword, endSession, requireUser } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";

export const DELETE = handle(async (req) => {
  const user = await requireUser();
  const { password } = await body(req, z.object({ password: z.string().max(200) }));
  const row = await one<{ password_hash: string }>("select password_hash from sidenote.users where id = $1", [user.id]);
  if (!(await checkPassword(password, row?.password_hash))) throw new HttpError(403, "That password isn't right.");
  await endSession();
  await query("delete from sidenote.users where id = $1", [user.id]); // notes, media and sessions go with it
  return Response.json({ ok: true });
});
