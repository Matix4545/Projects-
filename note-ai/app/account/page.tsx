import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { AccountForm, ManagePlan, StylePicker } from "@/components/AccountForm";
import { Notifications } from "@/components/Notifications";
import { Shell } from "@/components/Shell";
import { currentUser } from "@/lib/auth";
import { billingOn, freeNotes, isPlus, notesThisMonth } from "@/lib/billing";
import { one } from "@/lib/db";
import { getStreak } from "@/lib/notes";
import { pushKey } from "@/lib/push";

export const metadata: Metadata = { title: "You" };

export default async function Account() {
  const user = await currentUser();
  if (!user) redirect("/login");
  const day = (d: Date) => d.toLocaleDateString("en", { month: "long", day: "numeric" });
  const totals = (await one<{ notes: number; hours: number; learned: number; today: string }>(
    `select count(*)::int as notes, (coalesce(sum(duration), 0) / 3600)::float8 as hours,
       (select count(*)::int from sidenote.cards c join sidenote.notes m on m.id = c.note_id where m.user_id = $1 and m.deleted_at is null and c.interval_days >= 7) as learned,
       ((now() at time zone coalesce((select z.name from pg_timezone_names z join sidenote.users u on u.tz = z.name where u.id = $1 limit 1), 'UTC'))::date)::text as today
     from sidenote.notes where user_id = $1 and deleted_at is null`,
    [user.id],
  ))!;
  const streak = await getStreak(user.id, totals.today);
  const plus = isPlus(user);
  return (
    <Shell user={user}>
      <main className="page narrow">
        <h1>You</h1>
        <dl className="numbers">
          <div><dd>{totals.notes}</dd><dt>{totals.notes === 1 ? "note" : "notes"}</dt></div>
          <div><dd>{totals.learned}</dd><dt>cards you know well</dt></div>
          {streak > 0 && <div><dd>{streak}</dd><dt>{streak === 1 ? "day" : "days"} of review in a row</dt></div>}
        </dl>
        {billingOn() && (
          <section className="stack">
            <h2>{plus ? "Plus" : "Free plan"}</h2>
            <p>{!plus ? `${await notesThisMonth(user.id)} of ${freeNotes()} notes used this month.`
              : user.plan_status === "past_due" ? "Your last payment didn't go through. Update your card to keep Plus."
              : user.plan_ends ? `Cancelled. Plus stays on until ${day(user.plan_ends)}.`
              : user.plan_status === "trialing" && user.trial_end ? `Your trial ends on ${day(user.trial_end)}. Cancel before then and you pay nothing.`
              : "No monthly limit on notes."}</p>
            {!plus && <div><Link className="button" href="/plus">See Plus</Link></div>}
            {user.stripe_customer && user.stripe_subscription && <ManagePlan />}
          </section>
        )}
        <section className="stack"><h2>Preferences</h2><StylePicker initial={user.prefs.style ?? "outline"} /><Notifications manage publicKey={pushKey()} pitch="Know when notes are ready, and get one review question a day." /></section>
        <section className="stack"><h2>Account</h2><p>Signed in as {user.email}. Use the same account on another device to see the same notes.</p><AccountForm plus={plus} /></section>
      </main>
    </Shell>
  );
}
