import "server-only";
import { createHash, randomBytes, scrypt, timingSafeEqual } from "node:crypto";
import { promisify } from "node:util";
import { cookies } from "next/headers";
import { one, query } from "./db";
import { HttpError } from "./http";
import type { Style, Use } from "./types";

const COOKIE = "sidenote_session";
const DAYS = 60;
const derive = promisify(scrypt) as (pw: string, salt: Buffer, len: number) => Promise<Buffer>;
const sha = (s: string) => createHash("sha256").update(s).digest("hex");

export type User = {
  id: string;
  email: string;
  prefs: { use?: Use; style?: Style };
  stripe_customer: string | null;
  stripe_subscription: string | null;
  plan_status: string | null;
  trial_end: Date | null;
  plan_ends: Date | null;
};

export async function hashPassword(password: string) {
  const salt = randomBytes(16);
  return `${salt.toString("hex")}:${(await derive(password, salt, 64)).toString("hex")}`;
}

export async function checkPassword(password: string, stored: string | undefined) {
  // Do the same work for unknown emails, so timing does not reveal who has an account.
  const [salt, hash] = (stored ?? `${"0".repeat(32)}:${"0".repeat(128)}`).split(":");
  const got = await derive(password, Buffer.from(salt, "hex"), 64);
  return timingSafeEqual(got, Buffer.from(hash, "hex")) && stored !== undefined;
}

export async function startSession(userId: string) {
  const token = randomBytes(32).toString("base64url");
  await query("delete from sidenote.sessions where expires_at < now()");
  await query(
    "insert into sidenote.sessions (token_hash, user_id, expires_at) values ($1, $2, now() + make_interval(days => $3))",
    [sha(token), userId, DAYS],
  );
  (await cookies()).set(COOKIE, token, {
    httpOnly: true,
    sameSite: "lax",
    secure: process.env.NODE_ENV === "production",
    path: "/",
    maxAge: DAYS * 86400,
  });
}

export async function endSession() {
  const jar = await cookies();
  const token = jar.get(COOKIE)?.value;
  if (token) await query("delete from sidenote.sessions where token_hash = $1", [sha(token)]);
  jar.delete(COOKIE);
}

export async function currentUser(): Promise<User | undefined> {
  const token = (await cookies()).get(COOKIE)?.value;
  if (!token) return undefined;
  return one<User>(
    `select u.id, u.email, u.prefs, u.stripe_customer, u.stripe_subscription, u.plan_status, u.trial_end, u.plan_ends from sidenote.sessions s join sidenote.users u on u.id = s.user_id
     where s.token_hash = $1 and s.expires_at > now()`,
    [sha(token)],
  );
}

export async function requireUser() {
  const user = await currentUser();
  if (!user) throw new HttpError(401, "Please sign in again.");
  return user;
}

/** Counts one AI action against the daily limit, or refuses it. */
export async function spendAi(userId: string) {
  const limit = Number(process.env.DAILY_AI_LIMIT) || 60;
  const row = await one<{ count: number }>(
    `insert into sidenote.ai_usage (user_id, count) values ($1, 1)
     on conflict (user_id, day) do update set count = sidenote.ai_usage.count + 1
     where sidenote.ai_usage.count < $2 returning count`,
    [userId, limit],
  );
  if (!row) throw new HttpError(429, `You've used today's ${limit} AI actions. They reset tomorrow.`);
}
