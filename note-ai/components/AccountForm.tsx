"use client";
import { useState } from "react";
import { api, message } from "@/lib/client";
import { STYLES, type Style } from "@/lib/types";

export function StylePicker({ initial }: { initial: Style }) {
  const [state, setState] = useState("");
  return (
    <label>New notes are written as
      <select defaultValue={initial} onChange={(e) => { setState(""); api("/api/account", "PATCH", { style: e.target.value }).then(() => setState("Saved"), (err) => setState(message(err))); }}>
        {STYLES.map((s) => <option key={s.id} value={s.id}>{s.label}: {s.hint.toLowerCase()}</option>)}
      </select>
      <small role="status">{state}</small>
    </label>
  );
}

export function ManagePlan() {
  const [error, setError] = useState("");
  return (
    <>
      <div><button onClick={() => api<{ url: string }>("/api/billing/portal", "POST", {}).then((r) => { location.href = r.url; }, (e) => setError(message(e)))}>Change or cancel plan</button></div>
      {error && <p className="error" role="alert">{error}</p>}
    </>
  );
}

export function AccountForm({ plus }: { plus: boolean }) {
  const [error, setError] = useState("");
  const [open, setOpen] = useState(false);
  async function run(path: string, json?: unknown) {
    setError("");
    try { await api(path, "DELETE", json); location.href = "/"; } catch (e) { setError(message(e)); }
  }
  return (
    <>
      <div className="row"><button onClick={() => run("/api/auth")}>Sign out</button>{!open && <button className="link danger" onClick={() => setOpen(true)}>Delete my account</button>}</div>
      {open && (
        <form className="stack" method="post" onSubmit={(e) => { e.preventDefault(); run("/api/account", { password: new FormData(e.currentTarget).get("password") }); }}>
          <p>This deletes your notes, audio, cards and shared links right away{plus ? ", and cancels Plus" : ""}. It&apos;s the one thing here that can&apos;t be undone, so download anything you want to keep first.</p>
          <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
          <div className="row"><button className="danger">Delete account and notes</button><button type="button" onClick={() => setOpen(false)}>Keep my account</button></div>
        </form>
      )}
      {error && <p className="error" role="alert">{error}</p>}
    </>
  );
}
