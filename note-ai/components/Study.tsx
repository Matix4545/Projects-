"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";
import type { Note, QuizQuestion } from "@/lib/types";
import { Deck } from "./Deck";

type Kind = "flashcards" | "quiz";
type Props = { note: Note; onChange: (p: Partial<Note>) => void };

export function Study({ note, onChange }: Props) {
  const [kind, setKind] = useState<Kind>("flashcards");
  const [making, setMaking] = useState(false);
  const has = kind === "quiz" ? note.quiz : note.flashcards;
  const made = (p: Partial<Note>) => { onChange(p); setMaking(false); };
  const again = <button className="link" onClick={() => setMaking(true)}>{kind === "quiz" ? "Make a different quiz" : "Make different cards"}</button>;
  return (
    <div className="study">
      <div className="segmented">
        <button aria-pressed={kind === "flashcards"} onClick={() => { setKind("flashcards"); setMaking(false); }}>Cards</button>
        <button aria-pressed={kind === "quiz"} onClick={() => { setKind("quiz"); setMaking(false); }}>Quiz</button>
      </div>
      {!has || making ? <Maker key={kind} note={note} kind={kind} onMade={made} onCancel={making ? () => setMaking(false) : undefined} />
        : kind === "flashcards" ? (
          <Deck key={note.flashcards![0].id} cards={note.flashcards!} footer={again} next={(restart) => (
            <div className="row"><button className="primary" onClick={() => setKind("quiz")}>Try the quiz</button><button onClick={restart}>Go again</button></div>
          )} />
        ) : <Quiz key={note.quiz![0].question} quiz={note.quiz!} again={again} />}
    </div>
  );
}

function Maker({ note, kind, onMade, onCancel }: { note: Note; kind: Kind; onMade: (p: Partial<Note>) => void; onCancel?: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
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
    <form className="stack" onSubmit={submit}>
      <h2>{kind === "quiz" ? "See what stuck" : "New cards"}</h2>
      <p>{kind === "quiz" ? "Ten questions from this note, with the reason behind each answer." : onCancel ? "New cards replace the ones you have, and their review schedule starts over." : "Ten cards from this note. They join your daily review."}</p>
      <details>
        <summary>Change number, difficulty or topic</summary>
        <div className="stack">
          <label>How many<select name="count" defaultValue="10">{[5, 10, 20, 30, 40].map((n) => <option key={n}>{n}</option>)}</select></label>
          <label>Difficulty<select name="difficulty" defaultValue="medium"><option value="easy">Easy: recall</option><option value="medium">Medium: understanding</option><option value="hard">Hard: application</option></select></label>
          <label>Focus on (optional)<input name="focus" maxLength={200} placeholder="A topic from this note" /></label>
        </div>
      </details>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="row">
        <button className="primary" disabled={busy}>{busy ? "Writing…" : kind === "quiz" ? "Make a quiz" : "Make cards"}</button>
        {onCancel && !busy && <button type="button" onClick={onCancel}>Cancel</button>}
      </div>
    </form>
  );
}

function Quiz({ quiz, again }: { quiz: QuizQuestion[]; again: React.ReactNode }) {
  const [at, setAt] = useState(0);
  const [picks, setPicks] = useState<number[]>([]);
  if (at >= quiz.length) {
    const wrong = quiz.filter((q, i) => picks[i] !== q.answer);
    return (
      <div className="done stack">
        <p className="big">{quiz.length - wrong.length}<small> of {quiz.length}</small></p>
        {wrong.length ? (
          <>
            <h2>Worth another look</h2>
            <ul className="missed">{wrong.map((q, i) => <li key={i} dir="auto">{q.question}<b>{q.options[q.answer]}</b></li>)}</ul>
          </>
        ) : <p>All of them. You could teach this one.</p>}
        <div className="row"><button className="primary" onClick={() => { setAt(0); setPicks([]); }}>Try again</button>{again}</div>
      </div>
    );
  }
  const q = quiz[at];
  const pick = picks[at];
  return (
    <div className="deck">
      <progress value={at + (pick === undefined ? 0 : 1)} max={quiz.length} aria-label="Progress" />
      <h2 dir="auto">{q.question}</h2>
      <div className="options">
        {q.options.map((o, j) => {
          const state = pick === undefined ? "" : j === q.answer ? "right" : j === pick ? "wrong" : "";
          return (
            <button key={j} className={state} disabled={pick !== undefined} onClick={() => setPicks([...picks, j])}>
              <span dir="auto">{o}</span>{state === "right" && <b>Correct</b>}{state === "wrong" && <b>Your answer</b>}
            </button>
          );
        })}
      </div>
      {pick !== undefined && <p role="status" dir="auto">{q.explanation}</p>}
      <div className="thumb">{pick !== undefined && <button className="primary" onClick={() => setAt(at + 1)}>{at + 1 < quiz.length ? "Next question" : "See your score"}</button>}</div>
    </div>
  );
}
