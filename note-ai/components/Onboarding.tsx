"use client";
import Link from "next/link";
import { useState } from "react";
import { api, message } from "@/lib/client";
import { SAMPLES } from "@/lib/samples";
import { STYLES, type Plan, type Style, type Use } from "@/lib/types";
import { Icon } from "./Icon";
import { MarginTranscript } from "./MarginTranscript";
import { PlanPicker } from "./PlanPicker";

type Step = "use" | "sample" | "style" | "plan" | "account";

export function Onboarding({ plans, freeNotes, trialDays, needsCode }: { plans: Plan[] | null; freeNotes: number; trialDays: number; needsCode: boolean }) {
  const steps: Step[] = ["use", "sample", "style", ...(plans ? (["plan"] as const) : []), "account"];
  const [at, setAt] = useState(0);
  const [use, setUse] = useState<Use>("lectures");
  const [style, setStyle] = useState<Style>("outline");
  const [plan, setPlan] = useState<Plan["id"] | null>(null);
  const [flipped, setFlipped] = useState(false);
  const step = steps[at];
  const sample = SAMPLES[use];
  const go = (to: number) => { setAt(to); scrollTo(0, 0); };

  return (
    <main className="page narrow onboarding">
      <div className="bar">
        {at ? <button className="iconic" onClick={() => go(at - 1)}><Icon name="back" />Back</button> : <Link href="/" className="iconic"><Icon name="back" />Back</Link>}
        <progress value={at + 1} max={steps.length + 1} aria-label="Setup progress" />
      </div>

      {step === "use" && (
        <>
          <h1>What do you want to remember better?</h1>
          <div className="choices">
            {(Object.keys(SAMPLES) as Use[]).map((id) => (
              <button key={id} onClick={() => { setUse(id); setStyle(SAMPLES[id].style); setFlipped(false); go(1); }}><b>{SAMPLES[id].label}</b><small>{SAMPLES[id].hint}</small></button>
            ))}
          </div>
        </>
      )}

      {step === "sample" && (
        <>
          <h1>This is what you&apos;ll get back</h1>
          <figure>
            <MarginTranscript segments={sample.segments} margin={sample.margin} />
            <figcaption>A sample. Yours will use your own recordings.</figcaption>
          </figure>
          <p>And a card to keep it. Try this one:</p>
          <button className="card small" onClick={() => setFlipped(!flipped)} aria-live="polite">
            <span>{sample.card.front}</span>
            {flipped ? <span className="answer"><mark>{sample.card.back}</mark></span> : <small>Tap to check</small>}
          </button>
          <div className="thumb"><button className="primary" onClick={() => go(2)}>Continue</button></div>
        </>
      )}

      {step === "style" && (
        <>
          <h1>How should your notes read?</h1>
          <p>We picked one that suits {use === "ideas" ? "loose thoughts" : use}. You can change it for any note later.</p>
          <fieldset className="stack">
            <legend className="sr">Notes style</legend>
            {STYLES.map((s) => (
              <label key={s.id} className="plan"><input type="radio" name="style" checked={style === s.id} onChange={() => setStyle(s.id)} /><span><b>{s.label}</b><small>{s.hint}</small></span></label>
            ))}
          </fieldset>
          <div className="thumb"><button className="primary" onClick={() => go(3)}>Continue</button></div>
        </>
      )}

      {step === "plan" && plans && (
        <>
          <h1>Keep every {use === "lectures" ? "lecture" : use === "meetings" ? "meeting" : "idea"}, not just some</h1>
          <p>Your setup is ready. Free covers {freeNotes} notes a month with every feature. Plus takes the limit off.</p>
          <PlanPicker plans={plans} freeNotes={freeNotes} trialDays={trialDays} onPick={(p) => { setPlan(p); go(at + 1); }} onFree={() => { setPlan(null); go(at + 1); }} />
        </>
      )}

      {step === "account" && (
        <>
          <h1>Save your setup</h1>
          <p>{plan ? "Create your account, then add a card on Stripe's page to start the trial." : "An account keeps your notes on all your devices."}</p>
          <SignUp needsCode={needsCode} prefs={{ use, style }} plan={plan} />
        </>
      )}
    </main>
  );
}

function SignUp({ needsCode, prefs, plan }: { needsCode: boolean; prefs: { use: Use; style: Style }; plan: Plan["id"] | null }) {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = Object.fromEntries(new FormData(e.currentTarget));
    setBusy(true);
    setError("");
    try {
      await api("/api/auth", "POST", { ...form, mode: "signup", prefs, tz: Intl.DateTimeFormat().resolvedOptions().timeZone });
    } catch (err) {
      setError(message(err));
      return setBusy(false);
    }
    // The account exists now. If the payment page can't open, the plan page explains and offers it again.
    const next = plan ? await api<{ url: string }>("/api/billing/checkout", "POST", { plan }).then((r) => r.url, () => "/plus") : "/";
    location.href = next;
  }
  return (
    <form className="stack" method="post" onSubmit={submit}>
      <label>Email<input name="email" type="email" autoComplete="email" required /></label>
      <label>Password<input name="password" type="password" autoComplete="new-password" minLength={8} required /><small>At least 8 characters. We can&apos;t reset it yet, so keep it somewhere safe.</small></label>
      {needsCode && <label>Invite code<input name="code" autoComplete="off" required /></label>}
      {error && <p className="error" role="alert">{error}</p>}
      <div className="thumb"><button className="primary" disabled={busy}>{busy ? "One moment…" : plan ? "Create account and start trial" : "Create account"}</button></div>
      <Link href="/login">I already have an account</Link>
    </form>
  );
}
