import { z } from "zod";
import { writeFlashcards, writeQuiz } from "@/lib/ai";
import { requireUser, spendAi } from "@/lib/auth";
import { body, handle, HttpError } from "@/lib/http";
import { getNote, saveArtifact } from "@/lib/notes";

export const maxDuration = 300;

const Input = z.object({
  kind: z.enum(["flashcards", "quiz"]),
  count: z.number().int().min(3).max(40),
  difficulty: z.enum(["easy", "medium", "hard"]),
  focus: z.string().trim().max(200).default(""),
});

export const POST = handle<{ params: Promise<{ id: string }> }>(async (req, { params }) => {
  const user = await requireUser();
  const { kind, ...options } = await body(req, Input);
  const note = await getNote((await params).id, user.id);
  if (!note.transcript) throw new HttpError(409, "This note doesn't have a transcript yet.");
  await spendAi(user.id);
  const data = kind === "quiz" ? await writeQuiz(note.transcript, options) : await writeFlashcards(note.transcript, options);
  await saveArtifact(note.id, kind, "", data);
  return Response.json({ [kind]: data });
});
