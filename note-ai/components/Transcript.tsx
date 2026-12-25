import { clock } from "@/lib/transcript";
import type { Segment } from "@/lib/types";

export function Transcript({ segments, at, onSeek }: { segments: Segment[]; at?: number; onSeek?: (seconds: number) => void }) {
  const current = at === undefined ? -1 : segments.findLastIndex((s) => s.start !== null && s.start <= at + 0.05);
  return (
    <ol className="transcript">
      {segments.map((s, i) => (
        <li key={i} className={i === current ? "now" : undefined}>
          {s.start !== null && (onSeek
            ? <button className="stamp" onClick={() => onSeek(s.start!)} aria-label={`Play from ${clock(s.start)}`}>{clock(s.start)}</button>
            : <span className="stamp">{clock(s.start)}</span>)}
          <p dir="auto">
            {s.speaker && s.speaker !== segments[i - 1]?.speaker && <b>{s.speaker}</b>}
            <span>{s.text}</span>
          </p>
        </li>
      ))}
    </ol>
  );
}
