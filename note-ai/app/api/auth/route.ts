import { z } from "zod";
import { checkPassword, endSession, hashPassword, startSession } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";

const Input = z.object({
  mode: z.enum(["login", "signup"]),
  email: z.string().trim().toLowerCase().max(254).pipe(z.email("Enter a valid email address.")),
  password: z.string().max(200, "That password is too long."),
  code: z.string().max(200).optional(),
  prefs: z.object({ use: z.enum(["lectures", "meetings", "ideas"]), style: z.enum(["outline", "detailed", "cornell", "simple"]) }).partial().optional(),
  tz: z.string().max(60).optional(),
});

export const POST = handle(async (req) => {
  const { mode, email, password, code, prefs, tz } = await body(req, Input);

  if (mode === "signup") {
    if (process.env.SIGNUP_CODE && code?.trim() !== process.env.SIGNUP_CODE) throw new HttpError(403, "That invite code isn't right.");
    if (password.length < 8) throw new HttpError(400, "Use a password with at least 8 characters.");
    const user = await one<{ id: string }>(
      "insert into sidenote.users (email, password_hash, prefs, tz) values ($1, $2, $3, $4) on conflict (email) do nothing returning id",
      [email, await hashPassword(password), JSON.stringify(prefs ?? {}), tz ?? null],
    );
    if (!user) throw new HttpError(409, "There's already an account with this email. Sign in instead.");
    await startSession(user.id);
    return Response.json({ ok: true });
  }

  await query("delete from sidenote.login_failures where at < now() - interval '15 minutes'");
  const failures = await one<{ n: number }>("select count(*)::int as n from sidenote.login_failures where email = $1", [email]);
  if (failures!.n >= 10) throw new HttpError(429, "Too many attempts. Wait 15 minutes and try again.");

  const user = await one<{ id: string; password_hash: string }>("select id, password_hash from sidenote.users where email = $1", [email]);
  if (!(await checkPassword(password, user?.password_hash))) {
    await query("insert into sidenote.login_failures (email) values ($1)", [email]);
    throw new HttpError(401, "That email and password don't match.");
  }
  await query("delete from sidenote.login_failures where email = $1", [email]);
  await startSession(user!.id);
  return Response.json({ ok: true });
});

export const DELETE = handle(async () => {
  await endSession();
  return Response.json({ ok: true });
});
