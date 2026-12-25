import Link from "next/link";
import { Brand } from "@/components/Shell";

export default function NotFound() {
  return (
    <>
      <header className="top"><Brand /></header>
      <main className="page narrow stack">
        <h1>This page isn&apos;t here</h1>
        <p>The note was deleted, or whoever shared it turned the link off. If it's yours, deleted notes can be brought back right after deleting.</p>
        <div><Link className="button primary" href="/">Go to Sidenote</Link></div>
      </main>
    </>
  );
}
