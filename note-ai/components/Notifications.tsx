"use client";
import { useEffect, useState } from "react";
import { api, message } from "@/lib/client";

/** Offers notifications next to the thing they're about, instead of on first open. */
export function Notifications({ publicKey, pitch, manage }: { publicKey: string | null; pitch: string; manage?: boolean }) {
  const [state, setState] = useState<"unknown" | "off" | "on" | "blocked" | "install" | "no">("unknown");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!publicKey) return;
    if (!("serviceWorker" in navigator) || !("PushManager" in window)) {
      // iPhones only allow notifications for apps on the home screen.
      return setState(/iPhone|iPad/.test(navigator.userAgent) ? "install" : "no");
    }
    if (Notification.permission === "denied") return setState("blocked");
    navigator.serviceWorker.getRegistration().then((r) => r?.pushManager.getSubscription()).then((s) => setState(s ? "on" : "off"), () => setState("no"));
  }, [publicKey]);

  async function turnOn() {
    setError("");
    try {
      if ((await Notification.requestPermission()) !== "granted") return setState(Notification.permission === "denied" ? "blocked" : "off");
      await navigator.serviceWorker.register("/sw.js");
      const reg = await navigator.serviceWorker.ready;
      const sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: publicKey! });
      const { endpoint, keys } = sub.toJSON();
      await api("/api/push", "POST", { endpoint, keys, tz: Intl.DateTimeFormat().resolvedOptions().timeZone });
      setState("on");
    } catch (e) {
      setError(`Notifications couldn't be turned on. ${message(e)}`);
    }
  }

  async function turnOff() {
    setError("");
    try {
      const sub = await (await navigator.serviceWorker.ready).pushManager.getSubscription();
      if (sub) { await api("/api/push", "DELETE", { endpoint: sub.endpoint }); await sub.unsubscribe(); }
      setState("off");
    } catch (e) {
      setError(message(e));
    }
  }

  if (state === "unknown" || state === "no" || (state === "on" && !manage)) return null;
  if (!manage && state === "blocked") return null;
  return (
    <div className="offer">
      <p>{state === "on" ? "Notifications are on for this device."
        : state === "blocked" ? "Notifications are blocked for this site. You can allow them in your browser's site settings."
        : state === "install" ? "To get notifications on iPhone, tap Share, then Add to Home Screen, and open Sidenote from there."
        : pitch}</p>
      {state === "off" && <button onClick={turnOn}>Turn on notifications</button>}
      {state === "on" && <button onClick={turnOff}>Turn off</button>}
      {error && <p className="error" role="alert">{error}</p>}
    </div>
  );
}
