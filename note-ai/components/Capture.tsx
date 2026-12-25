"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { api, ApiError, message, putChunk } from "@/lib/client";
import { Icon } from "./Icon";
import { Recorder } from "./Recorder";

const PIECE = 3.5 * 1024 * 1024;
const TYPES: Record<string, string> = {
  mp3: "audio/mpeg", m4a: "audio/mp4", wav: "audio/wav", ogg: "audio/ogg", opus: "audio/ogg", oga: "audio/ogg", flac: "audio/flac",
  aac: "audio/aac", weba: "audio/webm", mp4: "video/mp4", mov: "video/quicktime", webm: "video/webm", mkv: "video/x-matroska", avi: "video/x-msvideo",
};

/** The dock at the bottom of home: record is one tap, the other two ways in sit beside it. */
export function Capture({ maxMb, autoStart }: { maxMb: number; autoStart: boolean }) {
  const router = useRouter();
  const [progress, setProgress] = useState<number | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [drag, setDrag] = useState(false);
  const picker = useRef<HTMLInputElement>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const uploadRef = useRef(upload);
  uploadRef.current = upload;

  // A file can be dropped anywhere on the page.
  useEffect(() => {
    const over = (e: DragEvent) => { if (e.dataTransfer?.types.includes("Files")) { e.preventDefault(); setDrag(true); } };
    const leave = (e: DragEvent) => { if (!e.relatedTarget) setDrag(false); };
    const drop = (e: DragEvent) => { e.preventDefault(); setDrag(false); const f = e.dataTransfer?.files[0]; if (f) uploadRef.current(f); };
    addEventListener("dragover", over); addEventListener("dragleave", leave); addEventListener("drop", drop);
    return () => { removeEventListener("dragover", over); removeEventListener("dragleave", leave); removeEventListener("drop", drop); };
  }, []);

  async function upload(file: File) {
    if (progress !== null) return;
    setError(null);
    const mime = /^(audio|video)\//.test(file.type) ? file.type : TYPES[file.name.split(".").pop()?.toLowerCase() ?? ""];
    if (!mime) return setError(new Error(`“${file.name}” isn't audio or video. MP3, M4A, WAV, MP4 and MOV all work.`));
    if (!file.size) return setError(new Error("That file is empty. Check that it plays, then try again."));
    if (file.size > maxMb * 1024 * 1024) return setError(new Error(`That file is ${Math.ceil(file.size / 1024 / 1024)} MB. Files can be up to ${maxMb} MB, so try the audio only.`));
    setProgress(0);
    let id = "";
    try {
      const source = mime.startsWith("video/") ? "video" : "audio";
      const title = file.name.replace(/\.[^.]+$/, "").slice(0, 200).trim() || "Untitled";
      ({ id } = await api<{ id: string }>("/api/notes", "POST", { source, title, mime }));
      const chunks = Math.ceil(file.size / PIECE);
      for (let i = 0; i < chunks; i++) {
        await putChunk(id, i, file.slice(i * PIECE, (i + 1) * PIECE));
        setProgress((i + 1) / chunks);
      }
      await api(`/api/notes/${id}/process`, "POST", { chunks });
      router.push(`/n/${id}`);
    } catch (e) {
      setError(e);
      setProgress(null);
      // The file is still on this device, so don't leave half of it in the library.
      if (id) api(`/api/notes/${id}?now`, "DELETE").catch(() => {});
    }
  }

  async function paste(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const text = String(new FormData(e.currentTarget).get("text"));
    setBusy(true);
    setError(null);
    try {
      const title = text.trim().split("\n")[0].slice(0, 80) || "Pasted text";
      const { id } = await api<{ id: string }>("/api/notes", "POST", { source: "text", title, text });
      router.push(`/n/${id}`);
    } catch (err) {
      setError(err);
      setBusy(false);
      dialog.current?.close(); // the text stays in the form
    }
  }

  return (
    <div className="dock">
      {error != null && (
        <div className="dock-message" role="alert">
          <p>{message(error)}</p>
          {error instanceof ApiError && error.status === 402 && <Link className="button" href="/plus">See Plus</Link>}
          <button className="link" aria-label="Dismiss" onClick={() => setError(null)}><Icon name="close" /></button>
        </div>
      )}
      {progress !== null ? (
        <div className="dock-message" role="status">
          <div className="grow">
            <p>{progress < 1 ? "Uploading. Keep this page open." : "Uploaded. Starting on your notes…"}</p>
            <progress value={progress} aria-label="Upload progress" />
          </div>
        </div>
      ) : (
        <div className="dock-row">
          <button className="side" onClick={() => picker.current?.click()}><Icon name="upload" />Upload</button>
          <Recorder onError={setError} autoStart={autoStart} />
          <button className="side" onClick={() => dialog.current?.showModal()}><Icon name="text" />Paste</button>
        </div>
      )}
      <input ref={picker} type="file" hidden accept="audio/*,video/*,.m4a,.mkv" onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ""; if (f) upload(f); }} />
      <dialog ref={dialog} aria-label="Paste text">
        <form className="stack" onSubmit={paste}>
          <h2>Paste text</h2>
          <textarea name="text" rows={9} required maxLength={500000} aria-label="Text to turn into notes" placeholder="An article, a transcript or your own rough notes" />
          <div className="row"><button className="primary" disabled={busy}>{busy ? "Starting…" : "Make notes"}</button><button type="button" onClick={() => dialog.current?.close()}>Cancel</button></div>
        </form>
      </dialog>
      {drag && <div className="dropzone">Drop your audio or video here</div>}
    </div>
  );
}
