import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { cache } from "react";
import { Header } from "@/components/Header";
import { Prose } from "@/components/Prose";
import { Transcript } from "@/components/Transcript";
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
  return (
    <>
      <Header />
      <main className="page reading">
        <h1>{note.title}</h1>
        {note.summary && <p className="summary" dir="auto">{note.summary}</p>}
        {note.action_items?.length ? <section className="todo"><h2>To do</h2><ul>{note.action_items.map((a, i) => <li key={i}>{a}</li>)}</ul></section> : null}
        <Prose>{note.body!}</Prose>
        {note.transcript && <details><summary>Transcript</summary><Transcript segments={note.transcript} /></details>}
      </main>
    </>
  );
}
