"use client";
import Link from "next/link";
import { useState } from "react";
import { api, message } from "@/lib/client";

export function LoginForm() {
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await api("/api/auth", "POST", { ...Object.fromEntries(new FormData(e.currentTarget)), mode: "login" });
      location.href = "/";
    } catch (err) {
      setError(message(err));
      setBusy(false);
    }
  }
  return (
    <form className="stack" method="post" onSubmit={submit}>
      <h1>Welcome back</h1>
      <label>Email<input name="email" type="email" autoComplete="email" required /></label>
      <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="thumb"><button className="primary" disabled={busy}>{busy ? "One moment…" : "Sign in"}</button></div>
      <Link href="/start">I&apos;m new here</Link>
    </form>
  );
}
