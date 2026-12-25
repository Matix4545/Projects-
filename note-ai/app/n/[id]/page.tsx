import type { Metadata } from "next";
import Link from "next/link";
import { notFound, redirect } from "next/navigation";
import { Header } from "@/components/Header";
import { NoteView } from "@/components/NoteView";
import { currentUser } from "@/lib/auth";
import { HttpError } from "@/lib/http";
import { getNote } from "@/lib/notes";

export const metadata: Metadata = { title: "Note" };

export default async function NotePage({ params }: { params: Promise<{ id: string }> }) {
  const user = await currentUser();
  if (!user) redirect("/login");
  const note = await getNote((await params).id, user.id).catch((e) => {
    if (e instanceof HttpError) notFound();
    throw e;
  });
  return (
    <>
      <Header><Link href="/">All notes</Link></Header>
      <NoteView initial={JSON.parse(JSON.stringify(note))} />
    </>
  );
}
