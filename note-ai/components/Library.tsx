"use client";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { api, message } from "@/lib/client";
import { clock } from "@/lib/transcript";
import type { NoteListItem } from "@/lib/types";
import { Composer } from "./Composer";

const SOURCE = { recording: "Recording", audio: "Audio file", video: "Video", text: "Text" };

export function Library({ initial, maxMb }: { initial: NoteListItem[]; maxMb: number }) {
  const [notes, setNotes] = useState(initial);
  const [search, setSearch] = useState("");
  const [error, setError] = useState("");
  const working = notes.some((n) => n.status === "processing");
  const first = useRef(true);

  useEffect(() => {
    let stop = false;
    const load = () =>
      api<{ notes: NoteListItem[] }>(`/api/notes?q=${encodeURIComponent(search)}`)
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

  return (
    <>
      <Composer maxMb={maxMb} />
      <section aria-label="Your notes">
        <div className="list-head">
          <h2>Your notes</h2>
          <input type="search" placeholder="Search notes and transcripts" aria-label="Search notes and transcripts" value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        {!notes.length && !error && (
          <p className="empty">{search ? `Nothing matches “${search}”.` : "Nothing here yet. Record something, add a file or paste text above to make your first note."}</p>
        )}
        <ul className="notes">
          {notes.map((n) => (
            <li key={n.id}>
              <Link href={`/n/${n.id}`}>
                <span className="when">
                  <time dateTime={n.created_at} suppressHydrationWarning>{new Date(n.created_at).toLocaleDateString(undefined, { month: "short", day: "numeric" })}</time>
                  <small>{SOURCE[n.source]}{n.duration ? `, ${clock(n.duration)}` : ""}</small>
                </span>
                <span className="what">
                  <strong>{n.title}</strong>
                  {n.status === "processing" && <span className="status">{n.stage === "transcribing" ? "Transcribing…" : "Writing notes…"}</span>}
                  {n.status === "failed" && <span className="status bad">Needs attention</span>}
                  {n.status === "uploading" && <span className="status bad">Not finished</span>}
                  {n.status === "ready" && n.summary && <span className="gist">{n.summary}</span>}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
