"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";

export function LoginForm({ startNew, needsCode }: { startNew: boolean; needsCode: boolean }) {
  const [signup, setSignup] = useState(startNew);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = Object.fromEntries(new FormData(e.currentTarget));
    setBusy(true);
    setError("");
    try {
      await api("/api/auth", "POST", { ...form, mode: signup ? "signup" : "login" });
      location.href = "/";
    } catch (err) {
      setError(message(err));
      setBusy(false);
    }
  }

  return (
    <form className="stack" method="post" onSubmit={submit}>
      <h1>{signup ? "Create an account" : "Sign in"}</h1>
      <label>Email<input name="email" type="email" autoComplete="email" required /></label>
      <label>
        Password
        <input name="password" type="password" autoComplete={signup ? "new-password" : "current-password"} minLength={signup ? 8 : undefined} required />
        {signup && <small>At least 8 characters. Password reset isn&apos;t available, so keep it somewhere safe.</small>}
      </label>
      {signup && needsCode && <label>Invite code<input name="code" autoComplete="off" required /></label>}
      {error && <p className="error" role="alert">{error}</p>}
      <button className="primary" disabled={busy}>{busy ? "One moment…" : signup ? "Create account" : "Sign in"}</button>
      <button type="button" className="link" onClick={() => { setSignup(!signup); setError(""); }}>
        {signup ? "I already have an account" : "I'm new here"}
      </button>
    </form>
  );
}
