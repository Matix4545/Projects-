import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { cache } from "react";
import Link from "next/link";
import { MarginTranscript } from "@/components/MarginTranscript";
import { Todo } from "@/components/NoteView";
import { Prose } from "@/components/Prose";
import { Brand } from "@/components/Shell";
import { currentUser } from "@/lib/auth";
import { getSharedNote } from "@/lib/notes";

type Props = { params: Promise<{ token: string }> };
const load = cache(getSharedNote);

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const note = await load((await params).token);
  return { title: note?.title ?? "Shared note", robots: { index: false } };
}

export default async function Shared({ params }: Props) {
  const note = await load((await params).token);
  if (!note) notFound();
  const user = await currentUser();
  return (
    <>
      <header className="top"><Brand />{!user && <Link href="/start">Make your own notes</Link>}</header>
      <main className="page reading">
        <h1>{note.title}</h1>
        {note.summary && <p className="summary" dir="auto">{note.summary}</p>}
        <Todo items={note.action_items} />
        <Prose>{note.body!}</Prose>
        {note.transcript && <section className="stack"><h2>What was said</h2><MarginTranscript segments={note.transcript} margin={note.margin ?? []} /></section>}
      </main>
    </>
  );
}
