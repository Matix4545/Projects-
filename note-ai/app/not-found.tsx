import Link from "next/link";
import { Header } from "@/components/Header";

export default function NotFound() {
  return (
    <>
      <Header />
      <main className="page narrow stack">
        <h1>This page isn&apos;t here</h1>
        <p>The note may have been deleted, or its link was turned off.</p>
        <Link href="/">Go to your notes</Link>
      </main>
    </>
  );
}
