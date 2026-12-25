"use client";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api, message } from "@/lib/client";
import type { Plan } from "@/lib/types";
import { PlanPicker } from "./PlanPicker";

export function PlusOffer(props: { plans: Plan[]; freeNotes: number; trialDays: number }) {
  const router = useRouter();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  return (
    <>
      {error && <p className="error" role="alert">{error}</p>}
      <PlanPicker {...props} busy={busy} freeLabel="Stay on Free" onFree={() => router.push("/")} onPick={async (plan) => {
        setBusy(true);
        setError("");
        try { location.href = (await api<{ url: string }>("/api/billing/checkout", "POST", { plan })).url; } catch (e) { setError(`${message(e)} You haven't been charged.`); setBusy(false); }
      }} />
    </>
  );
}
