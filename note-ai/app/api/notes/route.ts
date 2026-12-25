import { after } from "next/server";
import { z } from "zod";
import { requireUser, spendAi } from "@/lib/auth";
import { checkNoteAllowance } from "@/lib/billing";
import { one } from "@/lib/db";
import { body, handle, HttpError } from "@/lib/http";
import { claim, listNotes, processNote } from "@/lib/notes";
import { textToSegments } from "@/lib/transcript";

export const maxDuration = 300;

export const GET = handle(async (req) => {
  const user = await requireUser();
  const q = (new URL(req.url).searchParams.get("q") ?? "").trim().slice(0, 200);
  return Response.json({ notes: await listNotes(user.id, q) });
});

const title = z.string().trim().min(1).max(200);
const Input = z.discriminatedUnion("source", [
  z.object({ source: z.literal("text"), title, text: z.string().trim().min(1, "Paste some text first.").max(500_000, "That's more than 500,000 characters. Split it into parts.") }),
  z.object({
    source: z.enum(["recording", "audio", "video"]),
    title,
    mime: z.string().max(100).regex(/^(audio|video)\/[\w.+-]+(;\s*codecs=[\w.,"+ -]+)?$/, "That isn't an audio or video file."),
  }),
]);

export const POST = handle(async (req) => {
  const user = await requireUser();
  const input = await body(req, Input);
  const isText = input.source === "text";
  const segments = isText ? textToSegments(input.text) : null;
  if (isText && !segments?.length) throw new HttpError(400, "Paste some text first.");
  await checkNoteAllowance(user);
  if (isText) await spendAi(user.id);
  const note = await one<{ id: string }>(
    `insert into sidenote.notes (user_id, title, source, mime, status, style, transcript)
     values ($1, $2, $3, $4, 'uploading', $5, $6) returning id`,
    [user.id, input.title, input.source, isText ? null : input.mime, user.prefs.style ?? "outline", segments && JSON.stringify(segments)],
  );
  if (isText) {
    await claim(note!.id, user.id);
    after(() => processNote(note!.id));
  }
  return Response.json({ id: note!.id }, { status: 201 });
});
