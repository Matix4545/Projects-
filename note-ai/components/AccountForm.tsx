"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";

export function AccountForm() {
  const [error, setError] = useState("");
  const [open, setOpen] = useState(false);

  async function run(path: string, json?: unknown) {
    setError("");
    try {
      await api(path, "DELETE", json);
      location.href = "/";
    } catch (e) {
      setError(message(e));
    }
  }

  return (
    <>
      <button onClick={() => run("/api/auth")}>Sign out</button>
      {!open ? (
        <button className="link danger" onClick={() => setOpen(true)}>Delete my account</button>
      ) : (
        <form className="stack panel" method="post" onSubmit={(e) => { e.preventDefault(); run("/api/account", { password: new FormData(e.currentTarget).get("password") }); }}>
          <p>This permanently deletes your account, all notes and all audio. Shared links stop working.</p>
          <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
          <div className="row">
            <button className="danger">Delete account and notes</button>
            <button type="button" onClick={() => setOpen(false)}>Cancel</button>
          </div>
        </form>
      )}
      {error && <p className="error" role="alert">{error}</p>}
    </>
  );
}
