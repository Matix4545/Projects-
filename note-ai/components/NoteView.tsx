"use client";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { api, fileName, message, save, toMarkdown } from "@/lib/client";
import { clock } from "@/lib/transcript";
import { STYLES, type Note, type Style } from "@/lib/types";
import { Prose } from "./Prose";
import { Flashcards, Quiz } from "./Study";
import { Transcript } from "./Transcript";
import { Translate } from "./Translate";

const TABS = [["notes", "Notes"], ["transcript", "Transcript"], ["flashcards", "Flashcards"], ["quiz", "Quiz"], ["translate", "Translate"]] as const;
type Tab = (typeof TABS)[number][0];

export function NoteView({ initial }: { initial: Note }) {
  const router = useRouter();
  const [note, setNote] = useState(initial);
  const [tab, setTab] = useState<Tab>("notes");
  const [error, setError] = useState("");
  const [said, setSaid] = useState("");
  const [sharing, setSharing] = useState(false);
  const [at, setAt] = useState(0);
  const audio = useRef<HTMLAudioElement>(null);
  const processing = note.status === "processing";
  const url = `/api/notes/${note.id}`;
  const patch = (p: Partial<Note>) => setNote((n) => ({ ...n, ...p }));

  useEffect(() => {
    if (!processing) return;
    const t = setInterval(() => api<{ note: Note }>(url).then((r) => { setNote(r.note); setError(""); }, (e) => setError(message(e))), 2000);
    return () => clearInterval(t);
  }, [processing, url]);

  useEffect(() => {
    if (!said) return;
    const t = setTimeout(() => setSaid(""), 2500);
    return () => clearTimeout(t);
  }, [said]);

  async function attempt(fn: () => Promise<unknown>) {
    setError("");
    try { await fn(); } catch (e) { setError(message(e)); }
  }

  const process = (style?: Style) => attempt(async () => {
    await api(`${url}/process`, "POST", { style });
    patch({ status: "processing", stage: note.transcript ? "writing" : "transcribing", error: null, style: style ?? note.style });
  });

  const rename = (title: string) => {
    if (!title.trim() || title.trim() === note.title) return;
    attempt(async () => setNote((await api<{ note: Note }>(url, "PATCH", { title })).note));
  };

  const link = note.share_token && typeof location !== "undefined" ? `${location.origin}/s/${note.share_token}` : "";

  return (
    <main className="page note">
      <input
        className="title" aria-label="Title" key={note.title} defaultValue={note.title} maxLength={200}
        onBlur={(e) => { if (!e.target.value.trim()) e.target.value = note.title; rename(e.target.value); }}
        onKeyDown={(e) => { if (e.key === "Enter") e.currentTarget.blur(); if (e.key === "Escape") { e.currentTarget.value = note.title; e.currentTarget.blur(); } }}
      />
      <div className="meta">
        <span suppressHydrationWarning>{new Date(note.created_at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}{note.duration ? `, ${clock(note.duration)} long` : ""}</span>
        <span className="row">
          {note.body && <button onClick={() => setSharing(!sharing)} aria-expanded={sharing}>{note.share_token ? "Shared" : "Share"}</button>}
          {note.transcript && <button onClick={() => attempt(async () => { await navigator.clipboard.writeText(toMarkdown(note)); setSaid("Copied"); })}>{said || "Copy"}</button>}
          {note.transcript && <button onClick={() => save(new Blob([toMarkdown(note)], { type: "text/markdown" }), `${fileName(note.title)}.md`)}>Download</button>}
          <button className="link danger" onClick={() => { if (confirm("Delete this note, its audio and its study material? This can't be undone.")) attempt(async () => { await api(url, "DELETE"); router.push("/"); router.refresh(); }); }}>Delete</button>
        </span>
      </div>

      {sharing && (
        <div className="panel stack">
          {note.share_token ? (
            <>
              <p>Anyone with this link can read the notes and the transcript. They can&apos;t hear the audio or change anything.</p>
              <div className="row">
                <input readOnly value={link} aria-label="Shared link" onFocus={(e) => e.target.select()} />
                <button className="primary" onClick={() => attempt(async () => { await navigator.clipboard.writeText(link); setSaid("Copied"); })}>Copy link</button>
                <button onClick={() => attempt(async () => patch(await api<Partial<Note>>(`${url}/share`, "DELETE")))}>Turn off link</button>
              </div>
            </>
          ) : (
            <>
              <p>Create a link that lets anyone who has it read the notes and the transcript, without an account.</p>
              <div><button className="primary" onClick={() => attempt(async () => patch(await api<Partial<Note>>(`${url}/share`, "POST")))}>Create link</button></div>
            </>
          )}
        </div>
      )}
      {error && <p className="error" role="alert">{error}</p>}

      {processing && (
        <p className="working" role="status">
          <b>{note.stage === "transcribing" ? "Transcribing the audio…" : "Writing your notes…"}</b> You can close this page. The note will be here when you come back.
        </p>
      )}
      {note.status === "failed" && (
        <div className="panel stack">
          <p>{note.error}</p>
          <div className="row"><button className="primary" onClick={() => process()}>Retry</button></div>
        </div>
      )}
      {note.status === "uploading" && (
        <div className="panel stack">
          {note.has_media ? (
            <>
              <p>This {note.source === "recording" ? "recording" : "upload"} wasn&apos;t finished. If it&apos;s still running in another tab or on another device, finish it there. Otherwise, make notes from the part that was saved.</p>
              <div><button className="primary" onClick={() => process()}>Make notes from what was saved</button></div>
            </>
          ) : <p>No audio has been saved for this note yet.</p>}
        </div>
      )}

      {note.has_media && note.status !== "uploading" && (
        <div className={`player ${tab === "transcript" ? "follow" : ""}`}>
          <audio ref={audio} controls preload="metadata" src={`${url}/media`} onTimeUpdate={(e) => setAt(e.currentTarget.currentTime)} />
        </div>
      )}

      {note.transcript && (
        <>
          <div className="tabs under" role="tablist">
            {TABS.map(([id, label]) => (
              <button key={id} role="tab" id={`tab-${id}`} aria-controls="tabpanel" aria-selected={tab === id} onClick={() => setTab(id)}>{label}</button>
            ))}
          </div>
          <div role="tabpanel" id="tabpanel" aria-labelledby={`tab-${tab}`}>
            {tab === "notes" && <Notes note={note} busy={processing} onRewrite={process} onSave={async (body) => setNote((await api<{ note: Note }>(url, "PATCH", { body })).note)} />}
            {tab === "transcript" && (
              <Transcript segments={note.transcript} at={note.has_media ? at : undefined}
                onSeek={note.has_media ? (s) => { const a = audio.current; if (a) { a.currentTime = s; a.play().catch(() => {}); } } : undefined} />
            )}
            {tab === "flashcards" && <Flashcards note={note} onChange={patch} />}
            {tab === "quiz" && <Quiz note={note} onChange={patch} />}
            {tab === "translate" && <Translate note={note} onChange={patch} />}
          </div>
        </>
      )}
    </main>
  );
}

function Notes({ note, busy, onRewrite, onSave }: { note: Note; busy: boolean; onRewrite: (s: Style) => void; onSave: (body: string) => Promise<void> }) {
  const [draft, setDraft] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  if (note.body === null) return <p className="empty">{busy ? "The transcript is ready. Notes are on their way." : "There are no notes yet. The transcript is in the next tab."}</p>;

  if (draft !== null) {
    return (
      <div className="stack">
        <textarea className="editor" rows={22} value={draft} onChange={(e) => setDraft(e.target.value)} aria-label="Notes, in Markdown" />
        {error && <p className="error" role="alert">{error}</p>}
        <div className="row">
          <button className="primary" disabled={saving} onClick={async () => {
            setSaving(true);
            try { await onSave(draft); setDraft(null); setError(""); } catch (e) { setError(message(e)); }
            setSaving(false);
          }}>Save</button>
          <button onClick={() => { setDraft(null); setError(""); }}>Cancel</button>
        </div>
      </div>
    );
  }
  return (
    <div className="reading">
      {note.summary && <p className="summary" dir="auto">{note.summary}</p>}
      {note.action_items?.length ? <section className="todo"><h2>To do</h2><ul>{note.action_items.map((a, i) => <li key={i} dir="auto">{a}</li>)}</ul></section> : null}
      <Prose>{note.body}</Prose>
      <div className="row foot">
        <button disabled={busy} onClick={() => setDraft(note.body)}>Edit notes</button>
        <label className="inline">
          Rewrite as
          <select value="" disabled={busy} onChange={(e) => { const s = e.target.value as Style; if (s && confirm("Rewrite these notes from the transcript? This replaces the current version, including your edits.")) onRewrite(s); }}>
            <option value="">Choose a style</option>
            {STYLES.map((s) => <option key={s.id} value={s.id}>{s.label}: {s.hint.toLowerCase()}</option>)}
          </select>
        </label>
      </div>
    </div>
  );
}
