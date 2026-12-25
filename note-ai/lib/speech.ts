import "server-only";
import { HttpError } from "./http";
import { toSegments, type Word } from "./transcript";

export async function transcribe(file: Blob, filename: string) {
  const key = process.env.ELEVENLABS_API_KEY;
  if (!key) throw new HttpError(503, "Transcription isn't set up yet: ELEVENLABS_API_KEY is missing on the server.");

  const form = new FormData();
  form.set("model_id", process.env.ELEVENLABS_STT_MODEL || "scribe_v2");
  form.set("file", file, filename);
  form.set("diarize", "true");
  form.set("timestamps_granularity", "word");
  form.set("tag_audio_events", "false");

  const base = process.env.ELEVENLABS_BASE_URL || "https://api.elevenlabs.io";
  let res: Response;
  try {
    res = await fetch(`${base}/v1/speech-to-text`, { method: "POST", headers: { "xi-api-key": key }, body: form });
  } catch (e) {
    console.error("Speech-to-text request failed:", e);
    throw new HttpError(502, "Couldn't reach the transcription service. Your audio is saved, so you can retry.");
  }
  if (!res.ok) {
    console.error("Speech-to-text error", res.status, (await res.text()).slice(0, 1000));
    if (res.status === 401) throw new HttpError(502, "The transcription service rejected the server's API key or its quota is used up.");
    if (res.status === 429) throw new HttpError(502, "The transcription service is busy. Retry in a minute.");
    if (res.status === 400 || res.status === 422) throw new HttpError(422, "The transcription service couldn't read this file. Check that it plays and has sound.");
    throw new HttpError(502, "The transcription service had a problem. Your audio is saved, so you can retry.");
  }
  const data = (await res.json()) as { language_code: string; words: Word[]; audio_duration_secs?: number | null };
  const segments = toSegments(data.words);
  if (!segments.length) throw new HttpError(422, "There were no words to pick up in this one. The microphone may have been muted, covered or too far away.");
  const lastEnd = data.words.findLast((w) => w.end != null)?.end ?? null;
  return { segments, language: data.language_code, duration: data.audio_duration_secs ?? lastEnd };
}
