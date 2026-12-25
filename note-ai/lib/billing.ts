import "server-only";
import Stripe from "stripe";
import type { User } from "./auth";
import { one, query } from "./db";
import { HttpError } from "./http";
import type { Plan } from "./types";

export const TRIAL_DAYS = 7;
const PRICES = { yearly: "STRIPE_PRICE_YEARLY", monthly: "STRIPE_PRICE_MONTHLY" } as const;

/** Without all four settings there is no paid plan, and nothing is limited. */
export const billingOn = () =>
  Boolean(process.env.STRIPE_SECRET_KEY && process.env.STRIPE_WEBHOOK_SECRET && process.env.STRIPE_PRICE_YEARLY && process.env.STRIPE_PRICE_MONTHLY);

export const freeNotes = () => Number(process.env.FREE_NOTES_PER_MONTH) || 10;
export const isPlus = (user: Pick<User, "plan_status">) => ["trialing", "active", "past_due"].includes(user.plan_status ?? "");

let client: Stripe | undefined;
export function stripe() {
  if (!billingOn()) throw new HttpError(404, "There's no paid plan here.");
  const test = process.env.STRIPE_TEST_API ? new URL(process.env.STRIPE_TEST_API) : null;
  client ??= new Stripe(process.env.STRIPE_SECRET_KEY!, test ? { host: test.hostname, port: test.port, protocol: "http" } : {});
  return client;
}

let cached: { at: number; plans: Plan[] } | undefined;

/** The plans with their real prices, or null when there is no paid plan or Stripe can't be reached. */
export async function getPlans(): Promise<Plan[] | null> {
  if (!billingOn()) return null;
  if (cached && Date.now() - cached.at < 600_000) return cached.plans;
  try {
    const load = async (id: Plan["id"]): Promise<Plan> => {
      const price = await stripe().prices.retrieve(process.env[PRICES[id]]!);
      if (price.unit_amount === null) throw new Error(`${PRICES[id]} needs a fixed amount`);
      const format = new Intl.NumberFormat("en", { style: "currency", currency: price.currency });
      const amount = price.unit_amount / 10 ** (format.resolvedOptions().maximumFractionDigits ?? 2);
      return { id, total: format.format(amount), perMonth: format.format(id === "yearly" ? amount / 12 : amount) };
    };
    cached = { at: Date.now(), plans: await Promise.all([load("yearly"), load("monthly")]) };
    return cached.plans;
  } catch (e) {
    console.error("Couldn't load prices from Stripe:", e);
    return null;
  }
}

export async function checkoutUrl(user: User, plan: Plan["id"], origin: string) {
  if (isPlus(user)) throw new HttpError(409, "You're already on Plus.");
  let customer = user.stripe_customer;
  if (!customer) {
    customer = (await stripe().customers.create({ email: user.email }, { idempotencyKey: `customer-${user.id}` })).id;
    await query("update sidenote.users set stripe_customer = $2 where id = $1", [user.id, customer]);
  }
  const session = await stripe().checkout.sessions.create({
    mode: "subscription",
    customer,
    line_items: [{ price: process.env[PRICES[plan]]!, quantity: 1 }],
    // One trial per account: stripe_subscription stays set after a plan ends.
    subscription_data: user.stripe_subscription ? undefined : { trial_period_days: TRIAL_DAYS },
    integration_identifier: "sidenote_qhvtzkwm",
    success_url: `${origin}/plus?session_id={CHECKOUT_SESSION_ID}`,
    cancel_url: `${origin}/plus`,
  });
  return session.url!;
}

/** Copies the customer's current subscription from Stripe. Safe to run any number of times, in any order. */
export async function syncCustomer(customer: string) {
  const { data } = await stripe().subscriptions.list({ customer, status: "all", limit: 20 });
  const rank = (s: Stripe.Subscription) => (["trialing", "active", "past_due"].includes(s.status) ? 1 : 0);
  const sub = data.sort((a, b) => rank(b) - rank(a) || b.created - a.created)[0];
  if (!sub) return;
  const date = (t: number | null | undefined) => (t ? new Date(t * 1000).toISOString() : null);
  const ends = sub.cancel_at ?? (sub.cancel_at_period_end ? sub.items.data[0]?.current_period_end : null);
  await query(
    "update sidenote.users set stripe_subscription = $2, plan_status = $3, trial_end = $4, plan_ends = $5 where stripe_customer = $1",
    [customer, sub.id, sub.status, date(sub.trial_end), date(ends)],
  );
}

export async function notesThisMonth(userId: string) {
  const row = await one<{ n: number }>(
    "select coalesce(sum(notes), 0)::int as n from sidenote.ai_usage where user_id = $1 and day >= date_trunc('month', current_date)",
    [userId],
  );
  return row!.n;
}

/** Checked before a note is started, so a recording is never made and then refused. */
export async function checkNoteAllowance(user: User) {
  if (!billingOn() || isPlus(user) || (await notesThisMonth(user.id)) < freeNotes()) return;
  throw new HttpError(402, `You've made all ${freeNotes()} free notes for this month. Your notes and reviews keep working, and new notes open again on the 1st.`);
}

export const countNote = (userId: string) =>
  query("insert into sidenote.ai_usage (user_id, notes) values ($1, 1) on conflict (user_id, day) do update set notes = sidenote.ai_usage.notes + 1", [userId]);
