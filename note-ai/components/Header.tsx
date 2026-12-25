import Link from "next/link";

export function Header({ children }: { children?: React.ReactNode }) {
  return (
    <header className="top">
      <Link href="/" className="brand">
        <span>Side</span><mark>note</mark>
      </Link>
      <nav>{children}</nav>
    </header>
  );
}
