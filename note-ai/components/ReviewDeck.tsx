"use client";
import { useRouter } from "next/navigation";
import type { Flashcard } from "@/lib/types";
import { Deck } from "./Deck";

export function ReviewDeck({ cards }: { cards: Flashcard[] }) {
  const router = useRouter();
  return (
    <Deck key={cards[0].id} cards={cards} next={() => (
      <div className="row"><button className="primary" onClick={() => router.push("/")}>Back to notes</button>{cards.length === 20 && <button onClick={() => router.refresh()}>Review more</button>}</div>
    )} />
  );
}
