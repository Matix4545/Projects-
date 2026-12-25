import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { LoginForm } from "@/components/LoginForm";
import { Brand } from "@/components/Shell";
import { currentUser } from "@/lib/auth";

export const metadata: Metadata = { title: "Sign in" };

export default async function Login() {
  if (await currentUser()) redirect("/");
  return <><header className="top"><Brand /></header><main className="page narrow"><LoginForm /></main></>;
}
