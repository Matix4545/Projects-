"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { api, fileName, message, save, toMarkdown } from "@/lib/client";
import { clock } from "@/lib/transcript";
import { STYLES, type Note, type Style } from "@/lib/types";
import { Icon } from "./Icon";
import { MarginTranscript } from "./MarginTranscript";
import { Notifications } from "./Notifications";
import { Prose } from "./Prose";
import { Study } from "./Study";
import { Translate } from "./Translate";

const TABS = [["notes", "Notes"], ["transcript", "Transcript"], ["study", "Study"]] as const;
type Tab = (typeof TABS)[number][0] | "translate";

export function NoteView({ initial, publicKey }: { initial: Note; publicKey: string | null }) {
  const router = useRouter();
  const [note, setNote] = useState(initial);
  const [tab, setTab] = useState<Tab>("notes");
  const [error, setError] = useState("");
  const [said, setSaid] = useState("");
  const [at, setAt] = useState(0);
  const audio = useRef<HTMLAudioElement>(null);
  const share = useRef<HTMLDialogElement>(null);
  const menu = useRef<HTMLDetailsElement>(null);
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

  useEffect(() => {
    const close = (e: MouseEvent | KeyboardEvent) => {
      if (menu.current?.open && (e instanceof KeyboardEvent ? e.key === "Escape" : !menu.current.contains(e.target as Node))) menu.current.open = false;
    };
    addEventListener("click", close); addEventListener("keydown", close);
    return () => { removeEventListener("click", close); removeEventListener("keydown", close); };
  }, []);

  async function attempt(fn: () => Promise<unknown>) {
    setError("");
    try { await fn(); } catch (e) { setError(message(e)); }
  }
  const pick = (fn: () => unknown) => () => { if (menu.current) menu.current.open = false; fn(); };

  const process = (style?: Style) => attempt(async () => {
    await api(`${url}/process`, "POST", { style });
    patch({ status: "processing", stage: note.transcript ? "writing" : "transcribing", error: null, style: style ?? note.style });
  });
  const change = async (json: unknown) => setNote((await api<{ note: Note }>(url, "PATCH", json)).note);
  const rename = (title: string) => { if (title.trim() && title.trim() !== note.title) attempt(() => change({ title })); };
  const remove = () => attempt(async () => { await api(url, "DELETE"); router.push(`/?deleted=${note.id}`); });
  const link = note.share_token && typeof location !== "undefined" ? `${location.origin}/s/${note.share_token}` : "";

  return (
    <main className="page note">
      <div className="bar">
        <Link href="/" className="iconic"><Icon name="back" />Notes</Link>
        <span className="row">
          {note.body && <button className="iconic" onClick={() => share.current?.showModal()}><Icon name="share" />{note.share_token ? "Shared" : "Share"}</button>}
          <details className="menu" ref={menu}>
            <summary aria-label="More"><Icon name="more" /></summary>
            <div>
              {note.transcript && <button onClick={pick(() => setTab("translate"))}>Translate</button>}
              {note.transcript && <button onClick={pick(() => attempt(async () => { await navigator.clipboard.writeText(toMarkdown(note)); setSaid("Copied"); }))}>Copy everything</button>}
              {note.transcript && <button onClick={pick(() => save(new Blob([toMarkdown(note)], { type: "text/markdown" }), `${fileName(note.title)}.md`))}>Download</button>}
              <button className="danger" onClick={pick(remove)}>Delete note</button>
            </div>
          </details>
        </span>
      </div>
      <div>
        <input
          className="title" aria-label="Title" key={note.title} defaultValue={note.title} maxLength={200}
          onBlur={(e) => { if (!e.target.value.trim()) e.target.value = note.title; rename(e.target.value); }}
          onKeyDown={(e) => { if (e.key === "Enter") e.currentTarget.blur(); if (e.key === "Escape") { e.currentTarget.value = note.title; e.currentTarget.blur(); } }}
        />
        <small suppressHydrationWarning>{new Date(note.created_at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}{note.duration ? `, ${clock(note.duration)} long` : ""}</small>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      {said && <div className="toast" role="status">{said}</div>}

      {processing && (
        <>
          <ol className="steps" role="status">
            {([["Saved", true, false], ["Transcript", Boolean(note.transcript), note.stage === "transcribing"], ["Notes and cards", false, note.stage === "writing"]] as const).map(([label, done, now]) => (
              <li key={label} className={done ? "ok" : now ? "doing" : ""}>{done && <Icon name="check" />}<span>{label}{now && "…"}</span></li>
            ))}
          </ol>
          <p>You can close this page. The note will be here when you come back.</p>
          <Notifications publicKey={publicKey} pitch="Want to know when it's ready?" />
        </>
      )}
      {note.status === "failed" && (
        <div className="stack rescue">
          <p>{note.error}</p>
          <p>{note.transcript ? "Your transcript is safe, so this picks up from there." : note.source === "text" ? "Your text is safe." : "Your recording is safe."}</p>
          <div className="row"><button className="primary" onClick={() => process()}>Try again</button>{!note.transcript && <Link className="button" href="/?record=1">Record again</Link>}</div>
        </div>
      )}
      {note.status === "uploading" && (
        <div className="stack rescue">
          {note.has_media ? (
            <>
              <p>This {note.source === "recording" ? "recording" : "upload"} was interrupted, but we kept what arrived. If it&apos;s still running in another tab, finish it there. Otherwise you can make notes from the part that was saved.</p>
              <div><button className="primary" onClick={() => process()}>Make notes from what was saved</button></div>
            </>
          ) : <><p>Nothing was recorded here before it stopped.</p><div><Link className="button primary" href="/?record=1">Record again</Link></div></>}
        </div>
      )}

      {note.transcript && (
        <>
          <div className="tabs" role="tablist">
            {TABS.map(([id, label]) => <button key={id} role="tab" aria-controls="tabpanel" aria-selected={tab === id} onClick={() => setTab(id)}>{label}</button>)}
          </div>
          {note.has_media && (
            <div className="player" hidden={tab !== "transcript"}>
              <audio ref={audio} controls preload="metadata" src={`${url}/media`} onTimeUpdate={(e) => setAt(e.currentTarget.currentTime)} />
            </div>
          )}
          <div role="tabpanel" id="tabpanel">
            {tab === "notes" && <Notes note={note} busy={processing} onRewrite={process} onChange={change} />}
            {tab === "transcript" && (
              <MarginTranscript segments={note.transcript} margin={note.margin ?? []} at={note.has_media && at > 0 ? at : undefined}
                onSeek={note.has_media ? (s) => { const a = audio.current; if (a) { a.currentTime = s; a.play().catch(() => {}); } } : undefined} />
            )}
            {tab === "study" && <Study note={note} onChange={patch} />}
            {tab === "translate" && <Translate note={note} onChange={patch} />}
          </div>
        </>
      )}

      <dialog ref={share} aria-label="Share this note">
        <div className="stack">
          <h2>{note.share_token ? "This note has a link" : "Share this note"}</h2>
          <p>Anyone with the link can read the notes and the transcript, without an account. They can&apos;t hear the audio or change anything.</p>
          {note.share_token ? (
            <>
              <input readOnly value={link} aria-label="Shared link" onFocus={(e) => e.target.select()} />
              <div className="row">
                <button className="primary" onClick={() => attempt(async () => { await navigator.clipboard.writeText(link); setSaid("Link copied"); share.current?.close(); })}>Copy link</button>
                <button onClick={() => attempt(async () => patch(await api<Partial<Note>>(`${url}/share`, "DELETE")))}>Turn off link</button>
                <button className="link" onClick={() => share.current?.close()}>Close</button>
              </div>
            </>
          ) : (
            <div className="row">
              <button className="primary" onClick={() => attempt(async () => patch(await api<Partial<Note>>(`${url}/share`, "POST")))}>Create link</button>
              <button onClick={() => share.current?.close()}>Cancel</button>
            </div>
          )}
        </div>
      </dialog>
    </main>
  );
}

function Notes({ note, busy, onRewrite, onChange }: { note: Note; busy: boolean; onRewrite: (s: Style) => void; onChange: (json: unknown) => Promise<void> }) {
  const [draft, setDraft] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  if (note.body === null) return <p>{busy ? "The transcript is ready to read in the next tab. Notes are on their way." : "There are no notes yet, but the transcript is in the next tab."}</p>;

  async function run(json: unknown) {
    setSaving(true);
    setError("");
    try { await onChange(json); setDraft(null); } catch (e) { setError(message(e)); }
    setSaving(false);
  }

  if (draft !== null) {
    return (
      <div className="stack">
        <textarea className="editor" rows={22} value={draft} onChange={(e) => setDraft(e.target.value)} aria-label="Notes, in Markdown" />
        {error && <p className="error" role="alert">{error}</p>}
        <div className="row"><button className="primary" disabled={saving} onClick={() => run({ body: draft })}>Save</button><button onClick={() => { setDraft(null); setError(""); }}>Cancel</button></div>
      </div>
    );
  }
  return (
    <div className="reading">
      {note.summary && <p className="summary" dir="auto">{note.summary}</p>}
      <Todo items={note.action_items} />
      <Prose>{note.body}</Prose>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="row foot">
        <button disabled={busy} onClick={() => setDraft(note.body)}>Edit</button>
        <select aria-label="Rewrite in another style" value="" disabled={busy} onChange={(e) => { if (e.target.value) onRewrite(e.target.value as Style); }}>
          <option value="">Rewrite in another style</option>
          {STYLES.map((s) => <option key={s.id} value={s.id}>{s.label}: {s.hint.toLowerCase()}</option>)}
        </select>
        {note.has_previous && <button className="link" disabled={busy || saving} onClick={() => run({ restore: true })}>Bring back the previous version</button>}
      </div>
    </div>
  );
}

export function Todo({ items }: { items: string[] | null }) {
  if (!items?.length) return null;
  return <section className="todo"><h2>To do</h2><ul>{items.map((a, i) => <li key={i} dir="auto">{a}</li>)}</ul></section>;
}
