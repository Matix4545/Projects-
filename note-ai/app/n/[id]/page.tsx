import type { Metadata } from "next";
import { notFound, redirect } from "next/navigation";
import { NoteView } from "@/components/NoteView";
import { Shell } from "@/components/Shell";
import { currentUser } from "@/lib/auth";
import { HttpError } from "@/lib/http";
import { getNote } from "@/lib/notes";
import { pushKey } from "@/lib/push";

export const metadata: Metadata = { title: "Note" };

export default async function NotePage({ params }: { params: Promise<{ id: string }> }) {
  const user = await currentUser();
  if (!user) redirect("/login");
  const note = await getNote((await params).id, user.id).catch((e) => {
    if (e instanceof HttpError) notFound();
    throw e;
  });
  return (
    <Shell user={user}>
      <NoteView initial={JSON.parse(JSON.stringify(note))} publicKey={pushKey()} />
    </Shell>
  );
}
