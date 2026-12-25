import { after } from "next/server";
import { z } from "zod";
import { requireUser, spendAi } from "@/lib/auth";
import { one } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";
import { claim, getNote, processNote } from "@/lib/notes";

export const maxDuration = 300;

const Input = z.object({
  style: z.enum(["outline", "detailed", "cornell", "simple"]).optional(),
  chunks: z.number().int().positive().optional(),
});

export const POST = handle<{ params: Promise<{ id: string }> }>(async (req, { params }) => {
  const user = await requireUser();
  const input = await body(req, Input);
  const note = await getNote((await params).id, user.id);
  if (!note.transcript) {
    const got = await one<{ n: number; last: number | null }>(
      "select count(*)::int as n, max(seq) as last from sidenote.media_chunks where note_id = $1",
      [note.id],
    );
    if (!got!.n) throw new HttpError(409, "No audio was saved for this note.");
    if (got!.n !== got!.last! + 1 || (input.chunks && input.chunks !== got!.n)) {
      throw new HttpError(409, "Part of the audio didn't arrive. Retry the upload.");
    }
  }
  if (note.status === "processing") throw new HttpError(409, "This note is already being processed.");
  await spendAi(user.id);
  await claim(note.id, user.id, input.style);
  after(() => processNote(note.id)); // keeps going if the browser closes
  return Response.json({ ok: true }, { status: 202 });
});
