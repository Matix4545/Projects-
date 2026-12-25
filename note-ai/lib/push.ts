import "server-only";
import * as webpush from "web-push";
import { query } from "./db";

export const pushKey = () => (process.env.VAPID_PRIVATE_KEY && process.env.VAPID_PUBLIC_KEY) || null;

// The browser tells us where to send notifications. Only accept the real push services,
// so a made-up address can't turn this server against other machines.
const HOSTS = ["fcm.googleapis.com", ".push.services.mozilla.com", ".push.apple.com", ".notify.windows.com"];

export function allowedEndpoint(endpoint: string) {
  const url = URL.canParse(endpoint) ? new URL(endpoint) : null;
  if (url?.protocol !== "https:") return false;
  if (process.env.PUSH_TEST_HOST && url.host === process.env.PUSH_TEST_HOST) return true;
  return !url.port && HOSTS.some((h) => (h.startsWith(".") ? url.hostname.endsWith(h) : url.hostname === h));
}

export type Message = { title: string; body: string; url: string; tag: string };

/** Sends to all of a person's devices. Never throws: a notification must not break the work it reports on. */
export async function notify(userId: string, message: Message) {
  const publicKey = pushKey();
  if (!publicKey) return 0;
  const subs = await query<{ endpoint: string; keys: { p256dh: string; auth: string } }>(
    "select endpoint, keys from sidenote.push_subscriptions where user_id = $1",
    [userId],
  );
  const sent = await Promise.all(
    subs.map(async ({ endpoint, keys }) => {
      try {
        await webpush.sendNotification({ endpoint, keys }, JSON.stringify(message), {
          vapidDetails: { subject: process.env.VAPID_SUBJECT || "https://example.com", publicKey, privateKey: process.env.VAPID_PRIVATE_KEY! },
          TTL: 6 * 3600,
          timeout: 10_000,
        });
        return true;
      } catch (e) {
        const status = e instanceof webpush.WebPushError ? e.statusCode : 0;
        if (status === 404 || status === 410) await query("delete from sidenote.push_subscriptions where endpoint = $1", [endpoint]);
        else console.error("Notification failed:", e);
        return false;
      }
    }),
  );
  return sent.filter(Boolean).length;
}
