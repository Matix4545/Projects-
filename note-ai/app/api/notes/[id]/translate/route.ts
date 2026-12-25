import { z } from "zod";
import { translate } from "@/lib/ai";
import { requireUser, spendAi } from "@/lib/auth";
import { body, handle, HttpError } from "@/lib/http";
import { getNote, saveArtifact } from "@/lib/notes";
import { transcriptText } from "@/lib/transcript";
import { LANGUAGES, type Translation } from "@/lib/types";

export const maxDuration = 300;

const Input = z.object({ language: z.enum(LANGUAGES), target: z.enum(["notes", "transcript"]) });

export const POST = handle<{ params: Promise<{ id: string }> }>(async (req, { params }) => {
  const user = await requireUser();
  const { language, target } = await body(req, Input);
  const note = await getNote((await params).id, user.id);
  const text = target === "notes" ? note.body && `${note.summary}\n\n${note.body}` : note.transcript && transcriptText(note.transcript);
  if (!text) throw new HttpError(409, `This note doesn't have ${target === "notes" ? "notes" : "a transcript"} yet.`);
  await spendAi(user.id);
  const translation: Translation = { language, target, text: await translate(text, language) };
  await saveArtifact(note.id, "translation", `${target}:${language}`, translation);
  return Response.json({ translation });
});
