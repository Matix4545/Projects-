import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { Header } from "@/components/Header";
import { LoginForm } from "@/components/LoginForm";
import { currentUser } from "@/lib/auth";

export const metadata: Metadata = { title: "Sign in" };

export default async function Login({ searchParams }: { searchParams: Promise<{ new?: string }> }) {
  if (await currentUser()) redirect("/");
  return (
    <>
      <Header />
      <main className="page narrow">
        <LoginForm startNew={(await searchParams).new === "1"} needsCode={Boolean(process.env.SIGNUP_CODE)} />
      </main>
    </>
  );
}
