import "server-only";
import { writeNotes } from "./ai";
import { one, query } from "./db";
import { HttpError } from "./http";
import { transcribe } from "./speech";
import type { Flashcard, Note, NoteListItem, QuizQuestion, Segment, Source, Style, Translation } from "./types";

// A run that has shown no progress for this long was cut off (server restart, time limit).
const STALE = "interval '10 minutes'";

const LIST = `id, title, source, stage, summary, duration, created_at,
  case when status = 'processing' and processing_at < now() - ${STALE} then 'failed' else status end as status`;

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

export async function listNotes(userId: string, search = ""): Promise<NoteListItem[]> {
  const like = `%${search.replace(/[\\%_]/g, "\\$&")}%`;
  return query<NoteListItem>(
    `select ${LIST} from sidenote.notes where user_id = $1
     and ($2 = '%%' or title ilike $2 or summary ilike $2 or body ilike $2 or exists (
       select 1 from jsonb_array_elements(coalesce(transcript, '[]'::jsonb)) s where s->>'text' ilike $2))
     order by created_at desc limit 500`,
    [userId, like],
  );
}

async function loadNote(where: string, param: unknown[]): Promise<Note | undefined> {
  const note = await one<Note>(
    `select ${LIST}, language, transcript, body, action_items, style, share_token,
       case when status = 'processing' and processing_at < now() - ${STALE}
         then 'Processing was interrupted. Retry to pick up where it stopped.' else error end as error,
       exists (select 1 from sidenote.media_chunks m where m.note_id = n.id) as has_media
     from sidenote.notes n where ${where}`,
    param,
  );
  if (!note) return undefined;
  const made = await query<{ kind: string; data: unknown }>(
    "select kind, data from sidenote.artifacts where note_id = $1 order by created_at",
    [note.id],
  );
  note.flashcards = (made.find((a) => a.kind === "flashcards")?.data as Flashcard[]) ?? null;
  note.quiz = (made.find((a) => a.kind === "quiz")?.data as QuizQuestion[]) ?? null;
  note.translations = made.filter((a) => a.kind === "translation").map((a) => a.data as Translation);
  return note;
}

export async function getNote(id: string, userId: string): Promise<Note> {
  const note = UUID.test(id) ? await loadNote("n.id = $1 and n.user_id = $2", [id, userId]) : undefined;
  if (!note) throw new HttpError(404, "That note doesn't exist or was deleted.");
  return note;
}

export const getSharedNote = (token: string) => loadNote("n.share_token = $1 and n.body is not null", [token]);

/** Marks the note as processing, unless another run already has it. */
export async function claim(id: string, userId: string, style?: Style) {
  const row = await one(
    `update sidenote.notes set status = 'processing', error = null, processing_at = now(), updated_at = now(),
       stage = case when transcript is null then 'transcribing' else 'writing' end, style = coalesce($3, style)
     where id = $1 and user_id = $2 and (status <> 'processing' or processing_at < now() - ${STALE}) returning id`,
    [id, userId, style ?? null],
  );
  if (!row) throw new HttpError(409, "This note is already being processed.");
}

/** Transcribes if needed, then writes the notes. A retry resumes at the step that failed. */
export async function processNote(id: string) {
  try {
    const note = await one<{ transcript: Segment[] | null; source: Source; mime: string; style: Style; title: string; body: string | null }>(
      "select transcript, source, mime, style, title, body from sidenote.notes where id = $1",
      [id],
    );
    if (!note) return;
    let segments = note.transcript;
    if (!segments) {
      const chunks = await query<{ data: Uint8Array<ArrayBuffer> }>("select data from sidenote.media_chunks where note_id = $1 order by seq", [id]);
      const ext = note.mime.split("/")[1]?.split(";")[0] || "webm";
      const heard = await transcribe(new Blob(chunks.map((c) => c.data), { type: note.mime }), `recording.${ext}`);
      segments = heard.segments;
      await query(
        `update sidenote.notes set transcript = $2, language = $3, duration = $4, stage = 'writing', processing_at = now() where id = $1`,
        [id, JSON.stringify(segments), heard.language, heard.duration],
      );
      // Video is large and only its speech is needed. Audio stays, for playback.
      if (note.source === "video") await query("delete from sidenote.media_chunks where note_id = $1", [id]);
    }
    const written = await writeNotes(segments, note.style);
    // Keep the title on a rewrite: the person may have changed it.
    await query(
      `update sidenote.notes set title = $2, summary = $3, body = $4, action_items = $5,
         status = 'ready', stage = null, error = null, updated_at = now() where id = $1`,
      [id, note.body === null ? written.title : note.title, written.summary, written.notes, JSON.stringify(written.action_items)],
    );
    await query("delete from sidenote.artifacts where note_id = $1 and kind = 'translation' and data->>'target' = 'notes'", [id]);
  } catch (e) {
    if (!(e instanceof HttpError)) console.error("Processing failed:", e);
    const message = e instanceof HttpError ? e.message : "Something went wrong while processing. Try again.";
    await query("update sidenote.notes set status = 'failed', stage = null, error = $2 where id = $1", [id, message]);
  }
}

export async function saveArtifact(noteId: string, kind: "flashcards" | "quiz" | "translation", variant: string, data: unknown) {
  await query(
    `insert into sidenote.artifacts (note_id, kind, variant, data) values ($1, $2, $3, $4)
     on conflict (note_id, kind, variant) do update set data = excluded.data, created_at = now()`,
    [noteId, kind, variant, JSON.stringify(data)],
  );
}
