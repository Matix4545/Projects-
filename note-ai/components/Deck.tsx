"use client";
import { useRef, useState } from "react";
import { api, message, today } from "@/lib/client";
import { winLines, type Session } from "@/lib/review";
import type { Flashcard } from "@/lib/types";

/** Goes through cards one at a time. Missed cards come back at the end of the same session. */
export function Deck({ cards, next, footer }: { cards: Flashcard[]; next: (restart: () => void) => React.ReactNode; footer?: React.ReactNode }) {
  const [queue, setQueue] = useState(cards);
  const [flipped, setFlipped] = useState(false);
  const [error, setError] = useState("");
  const [win, setWin] = useState("");
  const missed = useRef(new Set<string>());
  const session = useRef<Session>({ known: 0, recovered: 0, longest: 0, streak: 0 });
  const saving = useRef<Promise<unknown>>(Promise.resolve());

  function restart() {
    session.current = { known: 0, recovered: 0, longest: 0, streak: 0 };
    missed.current.clear();
    setQueue([...cards].sort(() => Math.random() - 0.5));
    setWin("");
    setFlipped(false);
  }

  function answer(knew: boolean) {
    const [card, ...rest] = queue;
    const s = session.current;
    if (knew) { s.known++; if (missed.current.has(card.id)) s.recovered++; } else missed.current.add(card.id);
    setFlipped(false);
    setError("");
    setQueue(knew ? rest : [...rest, card]);
    // Answers are saved in the background, in order, so the next card is there at once.
    saving.current = saving.current.then(() =>
      api<{ days: number; cleared: boolean; streak: number }>("/api/review", "POST", { card: card.id, knew, day: today() }).then(
        (r) => { s.longest = Math.max(s.longest, r.days); s.streak = r.streak; if (r.cleared) dispatchEvent(new Event("card-cleared")); },
        (e) => setError(`That answer wasn't saved, so the card will come back. ${message(e)}`),
      ));
    if (knew && !rest.length) saving.current.then(() => { const lines = winLines(s); setWin(lines[Math.floor(Math.random() * lines.length)]); });
  }

  if (!queue.length) {
    return (
      <div className="done stack">
        <p className="big">{session.current.known}</p>
        <h2>{session.current.known === 1 ? "card" : "cards"} done</h2>
        <p role="status">{win || "Saving…"}</p>
        {error && <p className="error" role="alert">{error}</p>}
        {next(restart)}
      </div>
    );
  }
  const card = queue[0];
  return (
    <div className="deck">
      <progress value={cards.length - queue.length} max={cards.length} aria-label="Progress" />
      <button className="card" onClick={() => setFlipped(!flipped)} aria-live="polite">
        <span dir="auto">{card.front}</span>
        {flipped ? <span className="answer" dir="auto"><mark>{card.back}</mark></span> : <small>Say it to yourself, then tap to check</small>}
      </button>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="thumb">
        {flipped
          ? <><button onClick={() => answer(false)}>Not yet</button><button className="primary" onClick={() => answer(true)}>I knew it</button></>
          : <button className="primary" onClick={() => setFlipped(true)}>Show answer</button>}
      </div>
      {footer}
    </div>
  );
}
