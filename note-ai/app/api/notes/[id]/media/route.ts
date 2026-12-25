import { requireUser } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { handle, HttpError } from "@/lib/http";
import { getNote } from "@/lib/notes";
import { parseRange } from "@/lib/transcript";

type Ctx = { params: Promise<{ id: string }> };

// Files arrive in pieces, because hosts such as Vercel refuse request bodies over 4.5 MB.
// It also means a recording is already on the server while it is still being made.
const MAX_CHUNK = 4 * 1024 * 1024;
const MAX_PART = 3 * 1024 * 1024;

export const PUT = handle<Ctx>(async (req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  if (note.source === "text" || note.status !== "uploading") throw new HttpError(409, "This note already has its audio.");
  const seq = Number(new URL(req.url).searchParams.get("seq"));
  if (!Number.isInteger(seq) || seq < 0 || seq > 100_000) throw new HttpError(400, "Bad chunk number.");
  if (Number(req.headers.get("content-length")) > MAX_CHUNK) throw new HttpError(413, "Chunk too large.");
  const data = Buffer.from(await req.arrayBuffer());
  if (!data.length || data.length > MAX_CHUNK) throw new HttpError(413, "Chunk is empty or too large.");

  const maxMb = Number(process.env.MAX_UPLOAD_MB) || 200;
  const used = await one<{ total: number }>(
    "select coalesce(sum(size), 0)::int as total from sidenote.media_chunks where note_id = $1 and seq <> $2",
    [note.id, seq],
  );
  if (used!.total + data.length > maxMb * 1024 * 1024) throw new HttpError(413, `Files can be up to ${maxMb} MB.`);
  await query(
    `insert into sidenote.media_chunks (note_id, seq, size, data) values ($1, $2, $3, $4)
     on conflict (note_id, seq) do update set size = excluded.size, data = excluded.data`,
    [note.id, seq, data.length, data],
  );
  return Response.json({ ok: true });
});

export const GET = handle<Ctx>(async (req, { params }) => {
  const user = await requireUser();
  const { id } = await getNote((await params).id, user.id);
  const chunks = await query<{ seq: number; size: number }>("select seq, size from sidenote.media_chunks where note_id = $1 order by seq", [id]);
  const size = chunks.reduce((n, c) => n + c.size, 0);
  if (!size) throw new HttpError(404, "There's no audio for this note.");
  const { mime } = (await one<{ mime: string }>("select mime from sidenote.notes where id = $1", [id]))!;

  const headers: Record<string, string> = { "Content-Type": mime, "Accept-Ranges": "bytes", "Cache-Control": "private, no-store" };
  const range = parseRange(req.headers.get("range"), size);
  if (range === "invalid") return new Response(null, { status: 416, headers: { "Content-Range": `bytes */${size}` } });
  const start = range?.start ?? 0;
  // A partial answer may be shorter than what was asked for; players request the rest.
  const end = range ? Math.min(range.end, start + MAX_PART - 1) : size - 1;
  headers["Content-Length"] = String(end - start + 1);
  if (range) headers["Content-Range"] = `bytes ${start}-${end}/${size}`;

  let offset = 0;
  const wanted = chunks.flatMap((c) => {
    const from = Math.max(start - offset, 0);
    const to = Math.min(end - offset + 1, c.size);
    offset += c.size;
    return from < to ? [{ seq: c.seq, from, to }] : [];
  });
  const stream = new ReadableStream<Uint8Array>({
    async pull(controller) {
      const next = wanted.shift();
      if (!next) return controller.close();
      const row = await one<{ data: Uint8Array }>("select data from sidenote.media_chunks where note_id = $1 and seq = $2", [id, next.seq]);
      if (!row) return controller.error(new Error("Audio was deleted during playback"));
      controller.enqueue(new Uint8Array(row.data).subarray(next.from, next.to));
    },
  });
  return new Response(stream, { status: range ? 206 : 200, headers });
});
