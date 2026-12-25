import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { Onboarding } from "@/components/Onboarding";
import { currentUser } from "@/lib/auth";
import { freeNotes, getPlans, TRIAL_DAYS } from "@/lib/billing";

export const metadata: Metadata = { title: "Get started" };

export default async function Start() {
  if (await currentUser()) redirect("/");
  return <Onboarding plans={await getPlans()} freeNotes={freeNotes()} trialDays={TRIAL_DAYS} needsCode={Boolean(process.env.SIGNUP_CODE)} />;
}
