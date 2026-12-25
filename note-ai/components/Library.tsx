"use client";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { api, message } from "@/lib/client";
import { clock } from "@/lib/transcript";
import type { NoteListItem } from "@/lib/types";
import { Capture } from "./Capture";
import { Icon } from "./Icon";

export function Library({ initial, due, maxMb }: { initial: NoteListItem[]; due: number; maxMb: number }) {
  const params = useSearchParams();
  const [notes, setNotes] = useState(initial);
  const [search, setSearch] = useState("");
  const [error, setError] = useState("");
  const [deleted, setDeleted] = useState(params.get("deleted"));
  const working = notes.some((n) => n.status === "processing");
  const first = useRef(true);
  const list = (q: string) => api<{ notes: NoteListItem[] }>(`/api/notes?q=${encodeURIComponent(q)}`);

  useEffect(() => {
    let stop = false;
    const load = () => list(search)
      .then((r) => { if (!stop) { setNotes(r.notes); setError(""); } })
      .catch((e) => { if (!stop) setError(message(e)); });
    const wait = first.current ? undefined : setTimeout(load, 250);
    first.current = false;
    const poll = working ? setInterval(load, 3000) : undefined;
    // Pick up notes made on another device when coming back to this tab.
    const focus = () => { if (document.visibilityState === "visible") load(); };
    document.addEventListener("visibilitychange", focus);
    return () => { stop = true; clearTimeout(wait); clearInterval(poll); document.removeEventListener("visibilitychange", focus); };
  }, [search, working]);

  useEffect(() => {
    if (!deleted) return;
    history.replaceState(null, "", "/");
    const t = setTimeout(() => setDeleted(null), 12_000);
    return () => clearTimeout(t);
  }, [deleted]);

  async function undo() {
    try {
      await api(`/api/notes/${deleted}/restore`, "POST");
      setNotes((await list(search)).notes);
      setDeleted(null);
    } catch (e) {
      setError(message(e));
    }
  }

  const empty = !notes.length && !search;
  return (
    <>
      {!empty && (
        <div className="list-head">
          <h1>Notes</h1>
          <input type="search" placeholder="Search everything that was said" aria-label="Search notes and transcripts" value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      {due > 0 && !search && !empty && (
        <Link className="due" href="/review"><b>{due}</b><span>{due === 1 ? "card is" : "cards are"} ready to review<small>{due <= 6 ? "About a minute" : `About ${Math.ceil(Math.min(due, 20) / 6)} minutes`}</small></span></Link>
      )}
      {empty && (
        <div className="welcome">
          <h1>What do you want to remember today?</h1>
          <p>Press record and talk for half a minute. You&apos;ll see the words, what mattered in them, and your first flashcards.</p>
        </div>
      )}
      {!notes.length && search && (
        <div className="stack">
          <p>Nobody said “{search}” in your notes. Try one word, or a different spelling: names are often written the way they sound.</p>
          <div><button onClick={() => setSearch("")}>Show all notes</button></div>
        </div>
      )}
      <ul className="notes">
        {notes.map((n) => (
          <li key={n.id}>
            <Link href={`/n/${n.id}`}>
              <strong>{n.title}</strong>
              {n.status === "processing" && <span className="status">{n.stage === "transcribing" ? "Listening back…" : "Writing notes…"}</span>}
              {n.status === "failed" && <span className="status bad">Didn&apos;t finish. Open to retry</span>}
              {n.status === "uploading" && <span className="status bad">Recording was interrupted. Open to recover it</span>}
              {n.status === "ready" && n.summary && <span className="gist">{n.summary}</span>}
              <small suppressHydrationWarning>{new Date(n.created_at).toLocaleDateString(undefined, { month: "short", day: "numeric" })}{n.duration ? `, ${clock(n.duration)}` : ""}</small>
            </Link>
          </li>
        ))}
      </ul>
      <Capture maxMb={maxMb} autoStart={params.get("record") === "1"} />
      {deleted && <div className="toast" role="status">Note deleted <button className="link" onClick={undo}>Undo</button><button className="link" aria-label="Dismiss" onClick={() => setDeleted(null)}><Icon name="close" /></button></div>}
    </>
  );
}
