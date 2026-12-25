"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";
import { LANGUAGES, type Note, type Translation } from "@/lib/types";
import { Prose } from "./Prose";

const key = (t: Translation) => `${t.target}:${t.language}`;

export function Translate({ note, onChange }: { note: Note; onChange: (p: Partial<Note>) => void }) {
  const [open, setOpen] = useState(() => (note.translations[0] ? key(note.translations[0]) : ""));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const shown = note.translations.find((t) => key(t) === open);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    setBusy(true);
    setError("");
    try {
      const { translation } = await api<{ translation: Translation }>(`/api/notes/${note.id}/translate`, "POST", { language: f.get("language"), target: f.get("target") });
      onChange({ translations: [...note.translations.filter((t) => key(t) !== key(translation)), translation] });
      setOpen(key(translation));
    } catch (err) {
      setError(message(err));
    }
    setBusy(false);
  }

  return (
    <div className="stack">
      <form className="panel stack" onSubmit={submit}>
        <div className="row fields">
          <label>Translate<select name="target" defaultValue={note.body ? "notes" : "transcript"}>{note.body && <option value="notes">The notes</option>}<option value="transcript">The transcript</option></select></label>
          <label>Into<select name="language" defaultValue="Spanish">{LANGUAGES.map((l) => <option key={l}>{l}</option>)}</select></label>
          <button className="primary" disabled={busy}>{busy ? "Translating…" : "Translate"}</button>
        </div>
        {busy && <p role="status">A long transcript can take a few minutes.</p>}
        {error && <p className="error" role="alert">{error}</p>}
      </form>
      {note.translations.length > 1 && (
        <div className="row">{note.translations.map((t) => <button key={key(t)} aria-pressed={key(t) === open} onClick={() => setOpen(key(t))}>{t.language}, {t.target}</button>)}</div>
      )}
      {shown && <article className="reading"><h2>{shown.language}</h2><Prose>{shown.text}</Prose></article>}
    </div>
  );
}
