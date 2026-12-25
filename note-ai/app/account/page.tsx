import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { AccountForm } from "@/components/AccountForm";
import { Header } from "@/components/Header";
import { currentUser } from "@/lib/auth";

export const metadata: Metadata = { title: "Account" };

export default async function Account() {
  const user = await currentUser();
  if (!user) redirect("/login");
  return (
    <>
      <Header><Link href="/">All notes</Link></Header>
      <main className="page narrow stack">
        <h1>Account</h1>
        <p>Signed in as {user.email}. Sign in with the same account on another device to see the same notes.</p>
        <AccountForm />
      </main>
    </>
  );
}
