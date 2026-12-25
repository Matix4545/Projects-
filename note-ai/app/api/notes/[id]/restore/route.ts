import { requireUser } from "@/lib/auth";
import { query } from "@/lib/db";
import { handle, HttpError } from "@/lib/http";

/** Undoes a delete. */
export const POST = handle<{ params: Promise<{ id: string }> }>(async (_req, { params }) => {
  const user = await requireUser();
  const rows = await query("update sidenote.notes set deleted_at = null where id::text = $1 and user_id = $2 returning id", [(await params).id, user.id]);
  if (!rows.length) throw new HttpError(404, "That note is gone for good. Deleted notes are kept for 7 days.");
  return Response.json({ ok: true });
});
