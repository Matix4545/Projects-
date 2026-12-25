import type { Note } from "./types";
import { transcriptText } from "./transcript";

export class ApiError extends Error {
  status: number;
  constructor(text: string, status: number) {
    super(text);
    this.status = status;
  }
}

/** The date where the person is, as YYYY-MM-DD. */
export const today = () => new Date().toLocaleDateString("en-CA");

export async function api<T = unknown>(path: string, method = "GET", json?: unknown): Promise<T> {
  let res: Response;
  try {
    res = await fetch(path, {
      method,
      headers: json === undefined ? undefined : { "Content-Type": "application/json" },
      body: json === undefined ? undefined : JSON.stringify(json),
    });
  } catch {
    throw new Error("You seem to be offline. Check your connection and try again.");
  }
  const data = await res.json().catch(() => ({}));
  if (res.status === 401 && !path.startsWith("/api/auth")) location.href = "/login";
  if (!res.ok) throw new ApiError(data.error ?? `The server didn't answer as expected (${res.status}). Try again.`, res.status);
  return data as T;
}

export const message = (e: unknown) => (e instanceof Error ? e.message : "Something went wrong. Try again.");

class Refused extends Error {}

export async function putChunk(noteId: string, seq: number, blob: Blob) {
  for (let attempt = 0; ; attempt++) {
    try {
      const res = await fetch(`/api/notes/${noteId}/media?seq=${seq}`, { method: "PUT", body: blob });
      if (res.ok) return;
      const text = (await res.json().catch(() => ({}))).error ?? "The upload failed.";
      throw res.status < 500 ? new Refused(text) : new Error(text);
    } catch (e) {
      if (e instanceof Refused || attempt >= 4) throw e instanceof TypeError ? new Error("The connection dropped during the upload.") : e;
      await new Promise((r) => setTimeout(r, 1000 * 2 ** attempt));
    }
  }
}

export function save(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement("a"), { href: url, download: name });
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

export const fileName = (title: string) => title.replace(/[^\p{L}\p{N} _-]+/gu, "").trim().slice(0, 80) || "note";

export function toMarkdown(note: Note) {
  const parts = [`# ${note.title}`];
  if (note.summary) parts.push(note.summary);
  if (note.action_items?.length) parts.push(`## To do\n\n${note.action_items.map((a) => `- [ ] ${a}`).join("\n")}`);
  if (note.body) parts.push(note.body);
  if (note.flashcards) parts.push(`## Flashcards\n\n${note.flashcards.map((c) => `**${c.front}**\n${c.back}`).join("\n\n")}`);
  if (note.transcript) parts.push(`## Transcript\n\n${transcriptText(note.transcript)}`);
  return parts.join("\n\n") + "\n";
}
