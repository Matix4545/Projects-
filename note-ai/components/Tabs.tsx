"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import { Icon } from "./Icon";

export function Tabs({ due }: { due: number }) {
  const path = usePathname();
  const [left, setLeft] = useState(due);
  useEffect(() => setLeft(due), [due]);
  useEffect(() => {
    const cleared = () => setLeft((n) => Math.max(0, n - 1));
    addEventListener("card-cleared", cleared);
    return () => removeEventListener("card-cleared", cleared);
  }, []);
  const tab = (href: string, icon: "notes" | "review" | "you", label: string, active: boolean, count = 0) => (
    <Link href={href} aria-current={active ? "page" : undefined}>
      <Icon name={icon} />
      <span>{label}</span>
      {count > 0 && <b aria-label={`${count} ready`}>{count > 99 ? "99+" : count}</b>}
    </Link>
  );
  return (
    <nav className="tabbar" aria-label="Main">
      {tab("/", "notes", "Notes", path === "/" || path.startsWith("/n/"))}
      {tab("/review", "review", "Review", path === "/review", left)}
      {tab("/account", "you", "You", path === "/account" || path === "/plus")}
    </nav>
  );
}
