import Link from "next/link";
import { Library } from "@/components/Library";
import { MarginTranscript } from "@/components/MarginTranscript";
import { Brand, Shell } from "@/components/Shell";
import { currentUser, type User } from "@/lib/auth";
import { countDue, listNotes } from "@/lib/notes";
import { SAMPLES } from "@/lib/samples";

export default async function Home() {
  const user = await currentUser();
  if (!user) return <Landing />;
  const missing = [
    !process.env.ELEVENLABS_API_KEY && "ELEVENLABS_API_KEY",
    !process.env.ANTHROPIC_API_KEY && !process.env.ANTHROPIC_AUTH_TOKEN && "ANTHROPIC_API_KEY",
  ].filter((k) => typeof k === "string");
  const [notes, due] = await Promise.all([listNotes(user.id), countDue(user.id)]);
  return (
    <Shell user={user}>
      <main className="page home">
        {missing.length > 0 && <p className="notice">Setup isn&apos;t finished: add {missing.join(" and ")} on the server. Until then, new notes will fail.</p>}
        <PlanNotice user={user} />
        <Library initial={JSON.parse(JSON.stringify(notes))} due={due} maxMb={Number(process.env.MAX_UPLOAD_MB) || 200} />
      </main>
    </Shell>
  );
}

function PlanNotice({ user }: { user: User }) {
  if (user.plan_status === "past_due") {
    return <p className="notice">Your last payment didn&apos;t go through. Plus still works for now. <Link href="/account">Update your card</Link></p>;
  }
  const left = user.plan_status === "trialing" && !user.plan_ends && user.trial_end ? Math.ceil((user.trial_end.getTime() - Date.now()) / 86400_000) : 99;
  if (left > 2) return null;
  return <p className="notice">Your trial ends {left <= 1 ? "within a day" : "in 2 days"}, and then the plan you chose begins. <Link href="/account">Keep or cancel</Link></p>;
}

function Landing() {
  const { segments, margin } = SAMPLES.lectures;
  return (
    <>
      <header className="top"><Brand /><Link href="/login">Sign in</Link></header>
      <main className="landing">
        <div className="pitch">
          <h1>Listen now. The notes write themselves.</h1>
          <p>Sidenote records your lecture or meeting, marks the words that matter and writes a note beside each one. Then it helps you remember them.</p>
          <Link className="button primary" href="/start">Get started</Link>
        </div>
        <figure>
          <MarginTranscript segments={segments} margin={margin} />
          <figcaption>A sample lecture. Every note points at the exact words it came from.</figcaption>
        </figure>
      </main>
    </>
  );
}
