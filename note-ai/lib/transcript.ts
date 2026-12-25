import type { Segment } from "./types.ts";

export type Word = { text: string; start?: number | null; end?: number | null; type: string; speaker_id?: string | null };

const TARGET = 280; // characters before a new paragraph starts at the next sentence end
const HARD = 700; // ...or without one, for speech that has no punctuation

/** Groups timed words into readable paragraphs: one speaker each, split at sentence ends. */
export function toSegments(words: Word[]): Segment[] {
  const speakers = new Set(words.filter((w) => w.type === "word" && w.speaker_id).map((w) => w.speaker_id));
  const names = new Map([...speakers].map((id, i) => [id, `Speaker ${i + 1}`]));
  const out: Segment[] = [];
  let current: (Segment & { id: string | null | undefined }) | null = null;

  const flush = () => {
    if (current?.text.trim()) out.push({ start: current.start, speaker: current.speaker, text: current.text.trim() });
    current = null;
  };

  for (const w of words) {
    if (w.type === "audio_event") continue;
    if (w.type === "spacing") {
      if (current) current.text += w.text;
      continue;
    }
    if (current) {
      const c: Segment & { id: string | null | undefined } = current;
      const text = c.text.trimEnd();
      const sentenceEnded = /[.!?。！？…؟।]["'”’)]?$/.test(text);
      if (c.id !== w.speaker_id || (text.length > TARGET && sentenceEnded) || text.length > HARD) flush();
    }
    current ??= {
      id: w.speaker_id,
      start: w.start ?? null,
      // A label is only useful when more than one person speaks.
      speaker: speakers.size > 1 ? (names.get(w.speaker_id) ?? null) : null,
      text: "",
    };
    current.text += w.text;
  }
  flush();
  return out;
}

export function textToSegments(text: string): Segment[] {
  return text
    .replaceAll("\r\n", "\n")
    .split(/\n\s*\n/)
    .map((p) => p.trim())
    .filter(Boolean)
    .map((p) => ({ start: null, speaker: null, text: p }));
}

export function clock(seconds: number) {
  const s = Math.max(0, Math.floor(seconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const ss = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${ss}` : `${m}:${ss}`;
}

export function transcriptText(segments: Segment[], timestamps = true) {
  return segments
    .map((s) => `${timestamps && s.start !== null ? `[${clock(s.start)}] ` : ""}${s.speaker ? `${s.speaker}: ` : ""}${s.text}`)
    .join("\n\n");
}

/** Parses a single-range header. null: no usable range. "invalid": answer 416. */
export function parseRange(header: string | null, size: number): { start: number; end: number } | null | "invalid" {
  const m = header?.match(/^bytes=(\d*)-(\d*)$/);
  if (!m || (!m[1] && !m[2])) return null;
  const start = m[1] ? Number(m[1]) : Math.max(0, size - Number(m[2]));
  const end = m[1] && m[2] ? Math.min(Number(m[2]), size - 1) : size - 1;
  return start >= size || start > end ? "invalid" : { start, end };
}
