import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { Notifications } from "@/components/Notifications";
import { ReviewDeck } from "@/components/ReviewDeck";
import { Shell } from "@/components/Shell";
import { currentUser } from "@/lib/auth";
import { one, query } from "@/lib/db";
import { DUE } from "@/lib/notes";
import { pushKey } from "@/lib/push";
import type { Flashcard } from "@/lib/types";

export const metadata: Metadata = { title: "Review" };

export default async function Review() {
  const user = await currentUser();
  if (!user) redirect("/login");
  const cards = await query<Flashcard>(`select c.id, c.front, c.back ${DUE} order by c.due_at, c.pos limit 20`, [user.id]); // ReviewDeck offers more at 20
  const coming = await one<{ n: number; hours: number | null }>(
    `select count(*)::int as n, (extract(epoch from min(c.due_at) - now()) / 3600)::float8 as hours
     from sidenote.cards c join sidenote.notes n on n.id = c.note_id where n.user_id = $1 and n.deleted_at is null`,
    [user.id],
  );
  const when = (h: number) => (h < 12 ? "in a few hours" : h < 44 ? "tomorrow" : `in ${Math.round(h / 24)} days`);
  return (
    <Shell user={user}>
      <main className="page narrow">
        {cards.length ? <ReviewDeck cards={cards} /> : (
          <div className="stack done">
            <h1>{coming!.n ? "You're caught up" : "Your cards will show up here"}</h1>
            <p>{coming!.n
              ? `The next card comes back ${when(coming!.hours!)}, just before you'd forget it. Until then there's nothing to do here.`
              : "Every note comes with a few flashcards. Sidenote brings each one back just before you'd forget it."}</p>
            <div><Link className="button primary" href="/?record=1">Record something new</Link></div>
          </div>
        )}
        <Notifications publicKey={pushKey()} pitch="Get one question a day when cards are ready, and a message when a note is done." />
      </main>
    </Shell>
  );
}
