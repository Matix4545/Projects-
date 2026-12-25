import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { PlusOffer } from "@/components/PlusOffer";
import { Shell } from "@/components/Shell";
import { currentUser } from "@/lib/auth";
import { freeNotes, getPlans, isPlus, notesThisMonth, syncCustomer, TRIAL_DAYS } from "@/lib/billing";

export const metadata: Metadata = { title: "Plus" };

export default async function Plus({ searchParams }: { searchParams: Promise<{ session_id?: string }> }) {
  let user = await currentUser();
  if (!user) redirect("/login");
  // Coming back from checkout: don't make the person wait for the webhook.
  if ((await searchParams).session_id && user.stripe_customer && !isPlus(user)) {
    await syncCustomer(user.stripe_customer).catch((e) => console.error(e));
    user = (await currentUser())!;
  }
  const plans = isPlus(user) ? null : await getPlans();
  const used = await notesThisMonth(user.id);
  return (
    <Shell user={user}>
      <main className="page narrow">
        {isPlus(user) ? (
          <div className="stack done">
            <h1>Plus is on</h1>
            <p>{user.plan_status === "trialing" && user.trial_end ? `Your trial runs until ${user.trial_end.toLocaleDateString("en", { month: "long", day: "numeric" })}. We'll remind you in the app 2 days before.` : "Record as much as you like."}</p>
            <div className="row"><Link className="button primary" href="/?record=1">Record something</Link><Link className="button" href="/account">Manage plan</Link></div>
          </div>
        ) : plans ? (
          <>
            <h1>Record without counting</h1>
            <p>You&apos;ve made {used} of {freeNotes()} free notes this month. Everything you&apos;ve made stays yours on either plan.</p>
            <PlusOffer plans={plans} freeNotes={freeNotes()} trialDays={user.stripe_subscription ? 0 : TRIAL_DAYS} />
          </>
        ) : (
          <div className="stack"><h1>Plans aren&apos;t available right now</h1><p>You haven&apos;t been charged, and nothing about your account has changed.</p><div><Link className="button primary" href="/">Back to notes</Link></div></div>
        )}
      </main>
    </Shell>
  );
}
