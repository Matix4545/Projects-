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
  restore: z.literal(true).optional(), // bring back the version before the last rewrite
});

export const PATCH = handle<Ctx>(async (req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  const input = await body(req, Patch);
  if (input.restore) {
    await query(
      `update sidenote.notes set summary = previous->>'summary', body = previous->>'body', updated_at = now(),
         action_items = previous->'action_items', margin = previous->'margin',
         previous = jsonb_build_object('summary', summary, 'body', body, 'action_items', action_items, 'margin', margin)
       where id = $1 and previous is not null and status <> 'processing'`,
      [note.id],
    );
    return Response.json({ note: await getNote(note.id, user.id) });
  }
  await query("update sidenote.notes set title = coalesce($2, title), body = coalesce($3, body), updated_at = now() where id = $1", [
    note.id,
    input.title ?? null,
    input.body ?? null,
  ]);
  return Response.json({ note: await getNote(note.id, user.id) });
});

/** Hides the note for 7 days so it can be undone. `?now` deletes it for good, for discarded recordings and broken uploads. */
export const DELETE = handle<Ctx>(async (req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  const now = new URL(req.url).searchParams.has("now");
  await query(now ? "delete from sidenote.notes where id = $1" : "update sidenote.notes set deleted_at = now() where id = $1", [note.id]);
  return Response.json({ ok: true });
});
