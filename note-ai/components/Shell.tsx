import Link from "next/link";
import type { User } from "@/lib/auth";
import { countDue } from "@/lib/notes";
import { Tabs } from "./Tabs";

export const Brand = () => <Link href="/" className="brand">Side<mark>note</mark></Link>;

export async function Shell({ user, children }: { user: User; children: React.ReactNode }) {
  return (
    <>
      <header className="top"><Brand /><Tabs due={await countDue(user.id)} /></header>
      {children}
    </>
  );
}
