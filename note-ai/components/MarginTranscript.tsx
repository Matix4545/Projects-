import { clock, highlight } from "@/lib/transcript";
import type { MarginNote, Segment } from "@/lib/types";

/** The signature view: what was said, with the words that matter highlighted and a short note beside them. */
export function MarginTranscript({ segments, margin, at, onSeek }: {
  segments: Segment[]; margin: MarginNote[]; at?: number; onSeek?: (seconds: number) => void;
}) {
  const current = at === undefined ? -1 : segments.findLastIndex((s) => s.start !== null && s.start <= at + 0.05);
  let shown = 0;
  return (
    <ol className="transcript">
      {segments.map((s, i) => {
        const notes = margin.filter((m) => m.segment === i);
        const delay = notes.length ? Math.min(shown++, 6) * 0.18 : 0;
        return (
          <li key={i} className={i === current ? "now" : undefined} style={{ "--delay": `${delay}s` } as React.CSSProperties}>
            {s.start === null ? <span /> : onSeek
              ? <button className="stamp" onClick={() => onSeek(s.start!)} aria-label={`Play from ${clock(s.start)}`}>{clock(s.start)}</button>
              : <span className="stamp">{clock(s.start)}</span>}
            <p dir="auto">
              {s.speaker && s.speaker !== segments[i - 1]?.speaker && <b>{s.speaker}</b>}
              {highlight(s.text, notes.map((n) => n.quote)).map((part, j) => part.marked ? <mark key={j}>{part.text}</mark> : part.text)}
            </p>
            {notes.length > 0 && <aside dir="auto">{notes.map((n, j) => <span key={j}>{n.note}</span>)}</aside>}
          </li>
        );
      })}
    </ol>
  );
}
