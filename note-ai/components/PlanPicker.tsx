"use client";
import { useState } from "react";
import type { Plan } from "@/lib/types";

const DAY = 86400_000;

/** Two plans with their full price, what each day of the trial does, and a free way on that is as easy to find. */
export function PlanPicker({ plans, freeNotes, trialDays, onPick, onFree, busy, freeLabel }: {
  plans: Plan[]; freeNotes: number; trialDays: number; onPick: (plan: Plan["id"]) => void; onFree?: () => void; busy?: boolean; freeLabel?: string;
}) {
  const [chosen, setChosen] = useState<Plan["id"]>("yearly");
  const plan = plans.find((p) => p.id === chosen)!;
  const price = plan.id === "yearly" ? `${plan.total} a year` : `${plan.total} a month`;
  const on = (days: number) => new Date(Date.now() + days * DAY).toLocaleDateString(undefined, { month: "long", day: "numeric" });
  return (
    <div className="stack plans">
      <fieldset>
        <legend className="sr">Plan</legend>
        {plans.map((p) => (
          <label key={p.id} className="plan">
            <input type="radio" name="plan" checked={chosen === p.id} onChange={() => setChosen(p.id)} />
            <span><b>{p.id === "yearly" ? "Yearly" : "Monthly"}</b><small>{p.id === "yearly" ? `${p.total} once a year` : "Billed every month"}</small></span>
            <strong>{p.perMonth}<small> a month</small></strong>
          </label>
        ))}
      </fieldset>
      {trialDays > 0 && (
        <ol className="timeline">
          <li><b>Today</b><span>Plus is on. You pay nothing.</span></li>
          <li suppressHydrationWarning><b suppressHydrationWarning>{on(trialDays - 2)}</b><span>A reminder in the app, and a notification if you turned them on.</span></li>
          <li><b suppressHydrationWarning>{on(trialDays)}</b><span>{price} begins, unless you cancelled.</span></li>
        </ol>
      )}
      <table>
        <thead><tr><td /><th scope="col">Free</th><th scope="col">Plus</th></tr></thead>
        <tbody>
          <tr><th scope="row">New notes a month</th><td>{freeNotes}</td><td>No monthly limit</td></tr>
          <tr><th scope="row">Transcripts, margin notes, cards, quizzes, translation</th><td>Yes</td><td>Yes</td></tr>
        </tbody>
      </table>
      <div className="thumb">
        <button className="primary" disabled={busy} onClick={() => onPick(chosen)}>{busy ? "One moment…" : trialDays > 0 ? `Try Plus free for ${trialDays} days` : `Get Plus for ${price}`}</button>
        {onFree && <button disabled={busy} onClick={onFree}>{freeLabel ?? "Continue free"}</button>}
      </div>
      <small>{trialDays > 0 ? "Cancel any time under You." : "Renews automatically. Cancel any time under You."}</small>
    </div>
  );
}
