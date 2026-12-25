"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";
import type { Flashcard, Note, QuizQuestion } from "@/lib/types";

type Props = { note: Note; onChange: (p: Partial<Note>) => void };

function Maker({ note, kind, onMade, onCancel }: { note: Note; kind: "flashcards" | "quiz"; onMade: (p: Partial<Note>) => void; onCancel?: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const what = kind === "quiz" ? "questions" : "cards";
  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    setBusy(true);
    setError("");
    try {
      onMade(await api<Partial<Note>>(`/api/notes/${note.id}/study`, "POST", { kind, count: Number(f.get("count")), difficulty: f.get("difficulty"), focus: f.get("focus") }));
    } catch (err) {
      setError(message(err));
      setBusy(false);
    }
  }
  return (
    <form className="stack panel" onSubmit={submit}>
      <div className="row fields">
        <label>How many {what}<select name="count" defaultValue="10">{[5, 10, 20, 30, 40].map((n) => <option key={n}>{n}</option>)}</select></label>
        <label>Difficulty<select name="difficulty" defaultValue="medium"><option value="easy">Easy: recall</option><option value="medium">Medium: understanding</option><option value="hard">Hard: application</option></select></label>
        <label className="grow">Focus on (optional)<input name="focus" maxLength={200} placeholder="A topic from this note" /></label>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="row">
        <button className="primary" disabled={busy}>{busy ? `Writing ${what}…` : kind === "quiz" ? "Make a quiz" : "Make flashcards"}</button>
        {onCancel && !busy && <button type="button" onClick={onCancel}>Cancel</button>}
      </div>
    </form>
  );
}

export function Flashcards({ note, onChange }: Props) {
  const [remake, setRemake] = useState(false);
  if (!note.flashcards || remake) {
    return <Maker note={note} kind="flashcards" onCancel={remake ? () => setRemake(false) : undefined} onMade={(p) => { onChange(p); setRemake(false); }} />;
  }
  return <Deck cards={note.flashcards} onRemake={() => setRemake(true)} />;
}

function Deck({ cards, onRemake }: { cards: Flashcard[]; onRemake: () => void }) {
  const [queue, setQueue] = useState(() => cards.map((_, i) => i));
  const [flipped, setFlipped] = useState(false);
  const [known, setKnown] = useState(0);
  const restart = () => { setQueue(cards.map((_, i) => i).sort(() => Math.random() - 0.5)); setKnown(0); setFlipped(false); };

  if (!queue.length) {
    return (
      <div className="stack done">
        <h2>All {cards.length} cards learned</h2>
        <div className="row"><button className="primary" onClick={restart}>Shuffle and go again</button><button onClick={onRemake}>Make new cards</button></div>
      </div>
    );
  }
  const card = cards[queue[0]];
  const next = (knew: boolean) => {
    setFlipped(false);
    if (knew) setKnown(known + 1);
    setQueue(knew ? queue.slice(1) : [...queue.slice(1), queue[0]]); // missed cards come back at the end
  };
  return (
    <div className="stack">
      <progress value={known} max={cards.length} aria-label="Cards learned" />
      <button className={`card ${flipped ? "back" : ""}`} onClick={() => setFlipped(!flipped)} aria-live="polite">
        <small>{flipped ? "Answer" : "Question"}</small>
        <span dir="auto">{flipped ? card.back : card.front}</span>
      </button>
      <div className="row">
        {flipped ? (
          <><button className="primary" onClick={() => next(true)}>I knew it</button><button onClick={() => next(false)}>Show it again later</button></>
        ) : <button className="primary" onClick={() => setFlipped(true)}>Show answer</button>}
        <span className="count">{known} of {cards.length} learned</span>
        <button className="link" onClick={onRemake}>Make new cards</button>
      </div>
    </div>
  );
}

export function Quiz({ note, onChange }: Props) {
  const [remake, setRemake] = useState(false);
  if (!note.quiz || remake) {
    return <Maker note={note} kind="quiz" onCancel={remake ? () => setRemake(false) : undefined} onMade={(p) => { onChange(p); setRemake(false); }} />;
  }
  return <Questions quiz={note.quiz} onRemake={() => setRemake(true)} />;
}

function Questions({ quiz, onRemake }: { quiz: QuizQuestion[]; onRemake: () => void }) {
  const [picked, setPicked] = useState<Record<number, number>>({});
  const answered = Object.keys(picked).length;
  const right = quiz.filter((q, i) => picked[i] === q.answer).length;
  return (
    <div className="stack">
      <ol className="quiz">
        {quiz.map((q, i) => {
          const pick = picked[i];
          return (
            <li key={i}>
              <p className="q" dir="auto">{q.question}</p>
              <div className="options">
                {q.options.map((o, j) => {
                  const state = pick === undefined ? "" : j === q.answer ? "right" : j === pick ? "wrong" : "";
                  return (
                    <button key={j} className={state} disabled={pick !== undefined} onClick={() => setPicked({ ...picked, [i]: j })}>
                      <span dir="auto">{o}</span>{state === "right" && <b>Correct</b>}{state === "wrong" && <b>Your answer</b>}
                    </button>
                  );
                })}
              </div>
              {pick !== undefined && <p className="why" role="status" dir="auto">{q.explanation}</p>}
            </li>
          );
        })}
      </ol>
      <div className="row">
        <strong role="status">{answered === quiz.length ? `Final score: ${right} of ${quiz.length}` : `${answered} of ${quiz.length} answered`}</strong>
        {answered > 0 && <button onClick={() => setPicked({})}>Start over</button>}
        <button className="link" onClick={onRemake}>Make a new quiz</button>
      </div>
    </div>
  );
}
