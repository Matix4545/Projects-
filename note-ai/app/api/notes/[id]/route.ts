import { z } from "zod";
import { requireUser } from "@/lib/auth";
import { query } from "@/lib/db";
import { body, handle } from "@/lib/http";
import { getNote } from "@/lib/notes";

type Ctx = { params: Promise<{ id: string }> };

export const GET = handle<Ctx>(async (_req, { params }) => {
  const user = await requireUser();
  return Response.json({ note: await getNote((await params).id, user.id) });
});

const Patch = z.object({
  title: z.string().trim().min(1, "A note needs a title.").max(200).optional(),
  body: z.string().max(500_000).optional(),
});

export const PATCH = handle<Ctx>(async (req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  const input = await body(req, Patch);
  await query("update sidenote.notes set title = coalesce($2, title), body = coalesce($3, body), updated_at = now() where id = $1", [
    note.id,
    input.title ?? null,
    input.body ?? null,
  ]);
  return Response.json({ note: await getNote(note.id, user.id) });
});

export const DELETE = handle<Ctx>(async (_req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  await query("delete from sidenote.notes where id = $1", [note.id]);
  return Response.json({ ok: true });
});
