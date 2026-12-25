import { randomBytes } from "node:crypto";
import { requireUser } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { handle, HttpError } from "@/lib/http";
import { getNote } from "@/lib/notes";

type Ctx = { params: Promise<{ id: string }> };

export const POST = handle<Ctx>(async (_req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  if (!note.body) throw new HttpError(409, "There are no notes to share yet.");
  const row = await one<{ share_token: string }>(
    "update sidenote.notes set share_token = coalesce(share_token, $2) where id = $1 returning share_token",
    [note.id, randomBytes(18).toString("base64url")],
  );
  return Response.json({ share_token: row!.share_token });
});

export const DELETE = handle<Ctx>(async (_req, { params }) => {
  const user = await requireUser();
  const note = await getNote((await params).id, user.id);
  await query("update sidenote.notes set share_token = null where id = $1", [note.id]);
  return Response.json({ share_token: null });
});
