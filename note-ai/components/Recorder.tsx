"use client";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { api, message, putChunk, save } from "@/lib/client";
import { clock } from "@/lib/transcript";
import { Icon } from "./Icon";

type Phase = "idle" | "starting" | "recording" | "paused" | "saving" | "stuck";
const BARS = 48;

export function Recorder({ onError, autoStart }: { onError: (e: unknown) => void; autoStart: boolean }) {
  const router = useRouter();
  const [phase, setPhase] = useState<Phase>("idle");
  const [seconds, setSeconds] = useState(0);
  const [levels, setLevels] = useState<number[]>(() => Array(BARS).fill(0));
  const [error, setError] = useState("");
  const [behind, setBehind] = useState(false); // uploads are failing, audio is held here

  const rec = useRef<MediaRecorder | null>(null);
  const cleanup = useRef<() => void>(() => {});
  const noteId = useRef("");
  const pieces = useRef<Blob[]>([]); // everything recorded, so it can be saved by hand if the server can't be reached
  const sent = useRef(0);
  const sending = useRef<Promise<void> | null>(null);
  const panel = useCallback((el: HTMLDivElement | null) => el?.focus(), []);
  const active = phase !== "idle" && phase !== "starting";

  // Sends pieces in order, one at a time, while the recording is still running.
  const flush = useCallback((): Promise<void> => {
    sending.current ??= (async () => {
      try {
        while (sent.current < pieces.current.length) {
          await putChunk(noteId.current, sent.current, pieces.current[sent.current]);
          sent.current++;
        }
        setBehind(false);
      } catch (e) {
        setBehind(true);
        throw e;
      } finally {
        sending.current = null;
      }
    })();
    return sending.current;
  }, []);

  useEffect(() => () => { rec.current?.state !== "inactive" && rec.current?.stop(); cleanup.current(); }, []);

  useEffect(() => {
    if (!active) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    addEventListener("beforeunload", warn);
    return () => removeEventListener("beforeunload", warn);
  }, [active]);

  async function finish() {
    setPhase("saving");
    setError("");
    try {
      if (!pieces.current.length) throw new Error("Nothing was recorded.");
      await flush().catch(() => flush());
      await api(`/api/notes/${noteId.current}/process`, "POST", { chunks: pieces.current.length });
      router.push(`/n/${noteId.current}`);
    } catch (e) {
      setError(message(e));
      setPhase("stuck");
    }
  }

  // Opened from the "Record" shortcut on the app icon.
  const started = useRef(false);
  useEffect(() => {
    if (!autoStart || started.current) return;
    started.current = true;
    history.replaceState(null, "", "/");
    start();
  });

  function stop() {
    if (seconds < 3) {
      rec.current?.pause();
      setPhase("paused");
      return setError("That's only a couple of seconds, too short for notes. Resume and say a bit more, or discard it.");
    }
    rec.current?.stop();
  }

  async function start() {
    onError(null);
    setError("");
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
      return onError(new Error("This browser can't record here. Recording needs a secure (https) address and an up-to-date browser. Uploading a file still works."));
    }
    setPhase("starting");
    let stream: MediaStream | undefined;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mime = ["audio/webm;codecs=opus", "audio/mp4", "audio/ogg;codecs=opus"].find((t) => MediaRecorder.isTypeSupported(t));
      const recorder = new MediaRecorder(stream, { mimeType: mime, audioBitsPerSecond: 48000 });
      const title = `Recording, ${new Date().toLocaleString(undefined, { month: "short", day: "numeric", hour: "numeric", minute: "2-digit" })}`;
      const made = await api<{ id: string }>("/api/notes", "POST", { source: "recording", title, mime: recorder.mimeType || mime || "audio/webm" });
      noteId.current = made.id;
      pieces.current = [];
      sent.current = 0;

      const context = new AudioContext();
      const analyser = context.createAnalyser();
      context.createMediaStreamSource(stream).connect(analyser);
      const wave = new Uint8Array(analyser.fftSize);
      let elapsed = 0;
      let last = performance.now();
      const meter = setInterval(() => {
        const now = performance.now();
        if (recorder.state === "recording") {
          elapsed += now - last;
          setSeconds(elapsed / 1000);
          analyser.getByteTimeDomainData(wave);
          const loud = Math.sqrt(wave.reduce((sum, v) => sum + ((v - 128) / 128) ** 2, 0) / wave.length);
          setLevels((l) => [...l.slice(1), Math.min(1, loud * 5)]);
        }
        last = now;
      }, 100);

      // Phones stop recording when the screen locks, so keep it on where that's allowed.
      let lock: WakeLockSentinel | undefined;
      const stayAwake = () => { if (document.visibilityState === "visible") navigator.wakeLock?.request("screen").then((l) => (lock = l), () => {}); };
      stayAwake();
      document.addEventListener("visibilitychange", stayAwake);

      cleanup.current = () => {
        clearInterval(meter);
        document.removeEventListener("visibilitychange", stayAwake);
        lock?.release().catch(() => {});
        context.close().catch(() => {});
        stream?.getTracks().forEach((t) => t.stop());
        cleanup.current = () => {};
      };
      recorder.ondataavailable = (e) => {
        if (!e.data.size) return;
        pieces.current.push(e.data);
        flush().catch(() => {}); // tried again with the next piece and at the end
      };
      // Also fires if the microphone is unplugged, so nothing recorded is lost.
      recorder.onstop = () => { cleanup.current(); finish(); };
      recorder.start(5000);
      rec.current = recorder;
      setSeconds(0);
      setLevels(Array(BARS).fill(0));
      setPhase("recording");
    } catch (e) {
      stream?.getTracks().forEach((t) => t.stop());
      const name = e instanceof DOMException ? e.name : "";
      onError(
        name === "NotAllowedError" ? new Error("The microphone is blocked for this site. Allow it in your browser's site settings, then press Record again.")
        : name === "NotFoundError" ? new Error("No microphone was found. Plug one in, or upload a file instead.")
        : name ? new Error("The microphone couldn't be started. Another app may be using it: close that and try again.")
        : e,
      );
      setPhase("idle");
    }
  }

  async function discard() {
    if (!confirm("Discard this recording? It can't be recovered.")) return;
    const r = rec.current;
    if (r && r.state !== "inactive") { r.onstop = null; r.ondataavailable = null; r.stop(); }
    cleanup.current();
    await sending.current?.catch(() => {});
    api(`/api/notes/${noteId.current}?now`, "DELETE").catch(() => {});
    pieces.current = [];
    setBehind(false);
    setError("");
    setSeconds(0);
    setPhase("idle");
  }

  const live = phase === "recording" || phase === "paused";
  if (phase === "idle" || phase === "starting") {
    return (
      <button className="record" onClick={start} disabled={phase === "starting"}>
        <Icon name="mic" />{phase === "starting" ? "Allow the microphone" : "Record"}
      </button>
    );
  }
  return (
    <div className={`tape ${phase}`} role="dialog" aria-modal="true" aria-label="Recording" tabIndex={-1} ref={panel}>
      <p className="tape-state" role="status">
        {phase === "recording" ? "Recording" : phase === "paused" ? "Paused" : phase === "saving" ? "Saving the last few seconds…" : "Your recording is safe on this device"}
      </p>
      <output aria-label="Recorded time">{clock(seconds)}</output>
      <div className="meter" aria-hidden>{levels.map((l, i) => <i key={i} style={{ height: `${6 + l * 94}%` }} />)}</div>
      <div className="tape-note" role="status">
        {error ? <p className="error" role="alert">{error}</p>
          : behind && live ? <p>The connection dropped. Recording continues here and uploads when you&apos;re back online.</p>
          : live && <p>Saved as you speak. Keep this page open, and make sure everyone knows they&apos;re being recorded.</p>}
      </div>
      <div className="row">
        {live && <button className="primary" onClick={stop}>Finish and make notes</button>}
        {phase === "recording" && <button onClick={() => { rec.current?.pause(); setPhase("paused"); }}>Pause</button>}
        {phase === "paused" && <button onClick={() => { rec.current?.resume(); setError(""); setPhase("recording"); }}>Resume</button>}
        {phase === "stuck" && <button className="primary" onClick={finish}>Try again</button>}
        {phase === "stuck" && pieces.current.length > 0 && (
          <button onClick={() => save(new Blob(pieces.current, { type: rec.current?.mimeType }), `recording.${rec.current?.mimeType.includes("mp4") ? "m4a" : "webm"}`)}>Save audio to this device</button>
        )}
        {(live || phase === "stuck") && <button className="link danger" onClick={discard}>Discard</button>}
      </div>
    </div>
  );
}
