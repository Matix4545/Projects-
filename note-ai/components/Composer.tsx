"use client";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api, message, putChunk } from "@/lib/client";
import { STYLES, type Style } from "@/lib/types";
import { Recorder } from "./Recorder";

const PIECE = 3.5 * 1024 * 1024;
const TYPES: Record<string, string> = {
  mp3: "audio/mpeg", m4a: "audio/mp4", wav: "audio/wav", ogg: "audio/ogg", opus: "audio/ogg", oga: "audio/ogg", flac: "audio/flac",
  aac: "audio/aac", weba: "audio/webm", mp4: "video/mp4", mov: "video/quicktime", webm: "video/webm", mkv: "video/x-matroska", avi: "video/x-msvideo",
};

export function Composer({ maxMb }: { maxMb: number }) {
  const router = useRouter();
  const [mode, setMode] = useState<"record" | "file" | "text">("record");
  const [style, setStyle] = useState<Style>("outline");
  const [busy, setBusy] = useState(false); // recording or uploading
  const [progress, setProgress] = useState<number | null>(null);
  const [error, setError] = useState("");
  const [drag, setDrag] = useState(false);

  async function upload(file: File) {
    setError("");
    const mime = /^(audio|video)\//.test(file.type) ? file.type : TYPES[file.name.split(".").pop()?.toLowerCase() ?? ""];
    if (!mime) return setError("That isn't an audio or video file. Try MP3, M4A, WAV, MP4 or MOV.");
    if (!file.size) return setError("That file is empty.");
    if (file.size > maxMb * 1024 * 1024) return setError(`That file is ${Math.ceil(file.size / 1024 / 1024)} MB. Files can be up to ${maxMb} MB.`);
    setBusy(true);
    setProgress(0);
    let id = "";
    try {
      const source = mime.startsWith("video/") ? "video" : "audio";
      const title = file.name.replace(/\.[^.]+$/, "").slice(0, 200).trim() || "Untitled";
      ({ id } = await api<{ id: string }>("/api/notes", "POST", { source, title, mime, style }));
      const chunks = Math.ceil(file.size / PIECE);
      for (let i = 0; i < chunks; i++) {
        await putChunk(id, i, file.slice(i * PIECE, (i + 1) * PIECE));
        setProgress((i + 1) / chunks);
      }
      await api(`/api/notes/${id}/process`, "POST", { chunks });
      router.push(`/n/${id}`);
    } catch (e) {
      setError(message(e));
      setBusy(false);
      setProgress(null);
      // The file is still on this device, so don't leave half of it in the library.
      if (id) api(`/api/notes/${id}`, "DELETE").catch(() => {});
    }
  }

  async function paste(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const text = String(new FormData(e.currentTarget).get("text"));
    setBusy(true);
    setError("");
    try {
      const title = text.trim().split("\n")[0].slice(0, 80) || "Pasted text";
      const { id } = await api<{ id: string }>("/api/notes", "POST", { source: "text", title, text, style });
      router.push(`/n/${id}`);
    } catch (err) {
      setError(message(err));
      setBusy(false);
    }
  }

  return (
    <section className="composer" aria-label="New note">
      <div className="tabs">
        {([["record", "Record"], ["file", "Upload"], ["text", "Paste text"]] as const).map(([id, label]) => (
          <button key={id} aria-pressed={mode === id} disabled={busy} onClick={() => { setMode(id); setError(""); }}>{label}</button>
        ))}
        <label className="inline style-pick">
          Notes style
          <select value={style} disabled={busy} onChange={(e) => setStyle(e.target.value as Style)}>
            {STYLES.map((s) => <option key={s.id} value={s.id}>{s.label}</option>)}
          </select>
        </label>
      </div>

      {mode === "record" && <Recorder style={style} onBusy={setBusy} />}

      {mode === "file" && (progress !== null ? (
        <div className="drop">
          <p>{progress < 1 ? "Uploading… keep this page open." : "Starting transcription…"}</p>
          <progress value={progress} aria-label="Upload progress" />
        </div>
      ) : (
        <label
          className={`drop pick ${drag ? "over" : ""}`}
          onDragOver={(e) => { e.preventDefault(); setDrag(true); }}
          onDragLeave={() => setDrag(false)}
          onDrop={(e) => { e.preventDefault(); setDrag(false); if (e.dataTransfer.files[0]) upload(e.dataTransfer.files[0]); }}
        >
          <strong>Choose an audio or video file</strong>
          <span>or drop it here. Up to {maxMb} MB. Only the transcript of a video is kept.</span>
          <input type="file" accept="audio/*,video/*,.m4a,.mkv" onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ""; if (f) upload(f); }} />
        </label>
      ))}

      {mode === "text" && (
        <form className="stack" onSubmit={paste}>
          <textarea name="text" rows={7} required maxLength={500000} aria-label="Text to turn into notes" placeholder="Paste a transcript, an article or your own rough notes" />
          <div><button className="primary" disabled={busy}>{busy ? "Starting…" : "Make notes"}</button></div>
        </form>
      )}
      {error && <p className="error" role="alert">{error}</p>}
    </section>
  );
}
