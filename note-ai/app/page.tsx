import Link from "next/link";
import { Header } from "@/components/Header";
import { Library } from "@/components/Library";
import { currentUser } from "@/lib/auth";
import { listNotes } from "@/lib/notes";

export default async function Home() {
  const user = await currentUser();
  if (!user) return <Landing />;
  const missing = [
    !process.env.ELEVENLABS_API_KEY && "ELEVENLABS_API_KEY",
    !process.env.ANTHROPIC_API_KEY && !process.env.ANTHROPIC_AUTH_TOKEN && "ANTHROPIC_API_KEY",
  ].filter((k) => typeof k === "string");
  // Dates and other values go through JSON, as they do from the API.
  const notes = JSON.parse(JSON.stringify(await listNotes(user.id)));
  return (
    <>
      <Header><Link href="/account">Account</Link></Header>
      <main className="page">
        {missing.length > 0 && (
          <p className="notice">Setup isn&apos;t finished: add {missing.join(" and ")} on the server. Until then, new notes will fail.</p>
        )}
        <Library initial={notes} maxMb={Number(process.env.MAX_UPLOAD_MB) || 200} />
      </main>
    </>
  );
}

function Landing() {
  return (
    <>
      <Header><Link href="/login">Sign in</Link></Header>
      <main className="landing">
        <div className="pitch">
          <h1>Listen now. The notes write themselves.</h1>
          <p>
            Record a lecture, a meeting or a passing thought. Sidenote turns it into a transcript, clean notes, flashcards and a
            quiz, and translates them into more than 50 languages.
          </p>
          <Link className="button primary big" href="/login?new=1">Create an account</Link>
        </div>
        <figure className="sample" aria-label="Example of a transcript with its notes in the margin">
          <div className="sample-row">
            <time>12:04</time>
            <p>So the membrane isn&apos;t a wall, it&apos;s more of a doorman. <mark>Small, uncharged molecules walk straight through.</mark> Ions need a channel.</p>
            <aside>Passive diffusion: no energy, no protein</aside>
          </div>
          <div className="sample-row">
            <time>12:41</time>
            <p>And if the cell wants to push sodium out, against the gradient, <mark>it has to pay for that in ATP.</mark></p>
            <aside>Active transport costs ATP</aside>
          </div>
          <div className="sample-row">
            <time>13:20</time>
            <p>That one will be on the exam, so <mark>read chapter 7 before Thursday.</mark></p>
            <aside>To do: chapter 7 by Thursday</aside>
          </div>
        </figure>
      </main>
    </>
  );
}
