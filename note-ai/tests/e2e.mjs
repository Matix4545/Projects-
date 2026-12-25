// Drives the built app in Chromium with a fake microphone. Run `npm run build` first; needs Playwright.
// E2E_BILLING=off checks the app without a paid plan. Set E2E_DATABASE_URL to an empty Postgres database to test against Postgres instead of the local one.
import assert from "node:assert/strict";
import { execFileSync, spawn } from "node:child_process";
import { createECDH, randomBytes } from "node:crypto";
import { mkdirSync, readFileSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import Stripe from "stripe";
import { generateVAPIDKeys } from "web-push";
import { notesAnswer, now, startMocks, startPushService, state } from "./mock-services.mjs";

const require = createRequire(import.meta.url);
const { chromium } = require("playwright");
const ece = require("http_ece");
const port = Number(process.env.E2E_PORT || 3987);
const base = `http://localhost:${port}`;
const shots = process.env.E2E_SHOTS;
const dir = `.e2e/${port}`;
rmSync(dir, { recursive: true, force: true });
mkdirSync(dir, { recursive: true });
const billing = process.env.E2E_BILLING !== "off";
const vapid = generateVAPIDKeys();
execFileSync("openssl", ["req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2", "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost", "-keyout", `${dir}/key.pem`, "-out", `${dir}/cert.pem`], { stdio: "ignore" });

const mocks = await startMocks(port + 1);
const pushService = await startPushService(port + 2, { key: readFileSync(`${dir}/key.pem`), cert: readFileSync(`${dir}/cert.pem`) });
const app = spawn(process.execPath, ["node_modules/next/dist/bin/next", "start", "-p", String(port)], {
  stdio: ["ignore", "ignore", "pipe"],
  env: {
    ...process.env, DATABASE_URL: process.env.E2E_DATABASE_URL || "", LOCAL_DATA_DIR: `${dir}/data`, MAX_UPLOAD_MB: "9", SIGNUP_CODE: "letmein",
    ELEVENLABS_API_KEY: "test", ELEVENLABS_BASE_URL: `http://127.0.0.1:${port + 1}`, ANTHROPIC_API_KEY: "test", ANTHROPIC_BASE_URL: `http://127.0.0.1:${port + 1}`,
    VAPID_PUBLIC_KEY: vapid.publicKey, VAPID_PRIVATE_KEY: vapid.privateKey, PUSH_TEST_HOST: `localhost:${port + 2}`, NODE_EXTRA_CA_CERTS: `${dir}/cert.pem`, CRON_SECRET: "cron",
    ...(billing && { STRIPE_SECRET_KEY: "rk_test_x", STRIPE_WEBHOOK_SECRET: "whsec_test", STRIPE_PRICE_YEARLY: "price_y", STRIPE_PRICE_MONTHLY: "price_m", STRIPE_TEST_API: `http://127.0.0.1:${port + 1}`, FREE_NOTES_PER_MONTH: "2" }),
  },
});
let log = "";
app.stderr.on("data", (d) => (log += d));

// The full browser, because the smaller headless one always blocks notifications.
const browser = await chromium.launch({ channel: "chromium", args: ["--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream"] });
const step = async (name, fn) => { const t = Date.now(); await fn(); console.log(`ok  ${name} (${Date.now() - t} ms)`); };
const pageErrors = [];

try {
  for (let i = 0; ; i++) {
    if (await fetch(base).then((r) => r.ok, () => false)) break;
    if (i > 60) throw new Error("The app did not start");
    await new Promise((r) => setTimeout(r, 250));
  }
  const context = await browser.newContext({ permissions: ["microphone", "notifications", "clipboard-read", "clipboard-write"], viewport: { width: 1100, height: 850 } });
  const page = await context.newPage();
  page.setDefaultTimeout(10_000);
  page.on("pageerror", (e) => pageErrors.push(e.message));
  page.on("dialog", (d) => d.accept());
  const shot = async (name) => shots && page.screenshot({ path: `${shots}/${name}.png`, fullPage: true });
  const call = (path, method = "GET", json) => page.evaluate(async ([p, m, j]) => {
    const r = await fetch(p, { method: m, headers: j ? { "Content-Type": "application/json" } : {}, body: j ? JSON.stringify(j) : undefined });
    return { status: r.status, data: await r.json().catch(() => null) };
  }, [path, method, json]);
  let noteId;
  const phoneShot = async (name) => {
    await page.setViewportSize({ width: 390, height: 844 });
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `no sideways scroll: ${name}`);
    if (shots) await page.screenshot({ path: `${shots}/${name}-phone.png` });
    await page.setViewportSize({ width: 1100, height: 850 });
  };
  const event = async (type, customer, secret = "whsec_test") => {
    const payload = JSON.stringify({ id: "evt_1", object: "event", type, data: { object: { customer } } });
    const signature = await Stripe.webhooks.generateTestHeaderStringAsync({ payload, secret });
    return (await fetch(`${base}/api/billing/webhook`, { method: "POST", body: payload, headers: { "stripe-signature": signature } })).status;
  };
  const cron = async (secret = "cron") => (await fetch(`${base}/api/cron`, { headers: { Authorization: `Bearer ${secret}` } })).json();

  await step("onboarding: sample, style, plan, then account", async () => {
    await page.goto(base);
    await shot("landing");
    await phoneShot("landing");
    await page.getByRole("link", { name: "Get started" }).click();
    await page.getByRole("button", { name: "Meetings and interviews" }).click();
    await page.getByText("Decided: launch on the 8th").waitFor();
    await page.getByText("Why did the launch move to the 8th?").click();
    await page.getByText("On the 4th, support would have been alone").waitFor();
    await phoneShot("onboarding-sample");
    await page.getByRole("button", { name: "Continue" }).click();
    assert.ok(await page.getByRole("radio", { name: /Detailed/ }).isChecked(), "a style is already picked");
    await page.getByRole("radio", { name: /Cornell/ }).check();
    await page.getByRole("button", { name: "Continue" }).click();
    if (billing) {
      await page.getByText("$60.00 once a year").waitFor();
      await page.getByText("$5.00").waitFor();
      await shot("plans");
      await phoneShot("plans");
      await page.getByRole("button", { name: "Continue free" }).waitFor();
      await page.getByRole("button", { name: "Try Plus free for 7 days" }).click();
    }
    await page.getByLabel("Email").fill("Ana@example.com");
    await page.getByLabel("Password").fill("correct horse");
    await page.getByLabel("Invite code").fill("nope");
    await page.getByRole("button", { name: /^Create account/ }).click();
    await page.getByText("That invite code isn't right.").waitFor();
    await page.getByLabel("Invite code").fill("letmein");
    await page.getByRole("button", { name: /^Create account/ }).click();
    if (billing) {
      await page.getByRole("link", { name: "Pay" }).click();
      await page.getByRole("heading", { name: "Plus is on" }).waitFor();
      const sent = state.stripe.find((s) => s.call.endsWith("/checkout/sessions")).params;
      assert.equal(sent["line_items[0][price]"], "price_y");
      assert.equal(sent["subscription_data[trial_period_days]"], "7");
      await page.goto(base);
    }
    await page.getByText("What do you want to remember today?").waitFor();
    await shot("empty");
    await phoneShot("empty");
  });

  await step("record with pause, transcribe, write notes", async () => {
    await page.getByRole("button", { name: "Record", exact: true }).click();
    await page.getByRole("button", { name: "Finish and make notes" }).click();
    await page.getByText("too short for notes").waitFor();
    await page.getByRole("button", { name: "Resume" }).click();
    await page.waitForTimeout(6500); // long enough for a piece to upload mid-recording
    const mid = await call("/api/notes");
    assert.equal((await call(`/api/notes/${mid.data.notes[0].id}`)).data.note.has_media, true, "audio reaches the server while recording");
    await shot("recording");
    await phoneShot("recording");
    await page.getByRole("button", { name: "Pause" }).click();
    await page.getByRole("button", { name: "Resume" }).click();
    state.delay = 2500; // long enough to see the waiting screen
    await page.getByRole("button", { name: "Finish and make notes" }).click();
    await page.waitForURL("**/n/*");
    await page.getByText("Want to know when it's ready?").waitFor();
    if (shots) await shot("processing");
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    assert.equal(await page.getByLabel("Title").inputValue(), "How cells move things");
    state.delay = 300;
    noteId = page.url().split("/").pop();
    const up = state.uploads.at(-1);
    assert.equal(up.bytes.readUInt32BE(0), 0x1a45dfa3, "a valid WebM file was put back together");
    assert.match(up.type, /^audio\/webm/);
    const sent = state.claude.at(-1);
    assert.match(sent.messages[0].content[0].text, /#2 \[0:03\] Speaker 2: What about ions\?/);
    assert.match(sent.messages[0].content[1].text, /Cornell/, "the style from onboarding is used");
    assert.equal(await page.evaluate(() => window.hacked), undefined);
    await shot("note");
    await phoneShot("note");
  });

  await step("margin notes point at what was said; audio plays from a timestamp", async () => {
    await page.getByRole("tab", { name: "Transcript" }).click();
    assert.deepEqual(await page.locator(".transcript mark").allInnerTexts(), ["cross the membrane freely"], "an invented quote is not highlighted");
    assert.deepEqual(await page.locator(".transcript aside").allInnerTexts(), ["Diffusion needs no energy", "Ions need help"]);
    await page.getByRole("button", { name: "Play from 0:04" }).click();
    await page.waitForFunction(() => document.querySelector("audio").currentTime > 4.2);
    assert.match(await page.locator(".transcript .now").innerText(), /They need a channel/);
    await page.waitForTimeout(1200);
    await shot("transcript");
    await phoneShot("transcript");
    const r = await page.evaluate(async (id) => {
      const u = `/api/notes/${id}/media`;
      const full = new Uint8Array(await (await fetch(u)).arrayBuffer());
      const part = await fetch(u, { headers: { Range: "bytes=100-299" } });
      const bytes = new Uint8Array(await part.arrayBuffer());
      return { status: part.status, range: part.headers.get("content-range"), same: bytes.length === 200 && bytes.every((b, i) => b === full[100 + i]), size: full.length };
    }, noteId);
    assert.deepEqual([r.status, r.same, r.range], [206, true, `bytes 100-299/${r.size}`]);
    assert.equal(r.size, state.uploads.at(-1).bytes.length);
  });

  await step("daily review: starter cards, missed ones return, then caught up", async () => {
    await page.goto(base);
    await page.getByText("cards are ready to review").waitFor();
    await shot("home");
    await phoneShot("home");
    await page.getByRole("link", { name: /ready to review/ }).click();
    await page.getByText("Starter 1").waitFor();
    await page.getByRole("button", { name: "Show answer" }).click();
    await phoneShot("review");
    await page.getByRole("button", { name: "Not yet" }).click();
    for (const n of [2, 3, 1]) {
      await page.getByText(`Starter ${n}`).waitFor();
      await page.getByRole("button", { name: "Show answer" }).click();
      await page.getByRole("button", { name: "I knew it" }).click();
    }
    await page.getByText(/You got a card right|3 ideas you can now/).waitFor();
    assert.equal(await page.locator(".tabbar b").count(), 0, "the badge clears without a reload");
    await shot("review-done");
    await page.goto(`${base}/review`);
    await page.getByRole("heading", { name: "You're caught up" }).waitFor();
    await page.getByText("comes back tomorrow").waitFor();
    await page.goto(`${base}/account`);
    await page.getByText("day of review in a row").waitFor();
    await shot("you");
    await phoneShot("you");
  });

  await step("new cards replace old ones", async () => {
    await page.goto(`${base}/n/${noteId}`);
    await page.getByRole("tab", { name: "Study" }).click();
    await page.getByRole("button", { name: "Make different cards" }).click();
    await page.getByText("Change number").click();
    await page.getByLabel("Focus on").fill("ions");
    await page.getByRole("button", { name: "Make cards" }).click();
    await page.getByText("Front 1").waitFor();
    assert.match(state.claude.at(-1).messages[0].content[1].text, /"ions"/);
  });

  await step("quiz scores answers", async () => {
    await page.getByRole("button", { name: "Quiz", exact: true }).click();
    await page.getByRole("button", { name: "Make a quiz" }).click();
    await page.getByRole("button", { name: "Right 1" }).click();
    await page.getByText("Because 1.").waitFor();
    await page.getByRole("button", { name: "Next question" }).click();
    await page.getByRole("button", { name: "Wrong a" }).click();
    await shot("quiz");
    await page.getByRole("button", { name: "Next question" }).click();
    await page.getByRole("button", { name: "Right 3" }).click();
    await page.getByRole("button", { name: "See your score" }).click();
    await page.getByText("2 of 3").waitFor();
    await page.getByText("Right 2").waitFor();
  });

  await step("translate", async () => {
    await page.locator("summary[aria-label=More]").click();
    await page.getByRole("button", { name: "Translate" }).click();
    await page.getByRole("button", { name: "Translate", exact: true }).click();
    await page.getByRole("heading", { name: "Transporte pasivo" }).waitFor();
  });

  await step("edit, rewrite, bring back, rename, and find by transcript text", async () => {
    await page.getByRole("tab", { name: "Notes" }).click();
    await page.getByRole("button", { name: "Edit" }).click();
    await page.getByLabel("Notes, in Markdown").fill("## My own heading");
    await page.getByRole("button", { name: "Save" }).click();
    await page.getByRole("heading", { name: "My own heading" }).waitFor();
    await page.getByLabel("Rewrite in another style").selectOption("simple");
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    await page.getByRole("button", { name: "Bring back the previous version" }).click();
    await page.getByRole("heading", { name: "My own heading" }).waitFor();
    await page.getByLabel("Title").fill("Biology 101");
    await page.getByLabel("Title").press("Enter");
    await page.waitForTimeout(400);
    await page.goto(base);
    await page.getByLabel("Search notes").fill("need a channel");
    await page.getByText("Biology 101").waitFor();
    await page.getByLabel("Search notes").fill("100%");
    await page.getByText("Nobody said “100%”").waitFor();
  });

  await step("deleting can be undone", async () => {
    await page.goto(`${base}/n/${noteId}`);
    await page.locator("summary[aria-label=More]").click();
    await page.getByRole("button", { name: "Delete note" }).click();
    await page.getByText("Note deleted").waitFor();
    assert.equal((await call(`/api/notes/${noteId}`)).status, 404);
    await phoneShot("undo");
    await page.getByRole("button", { name: "Undo" }).click();
    await page.getByText("Biology 101").waitFor();
    assert.equal((await call(`/api/notes/${noteId}`)).status, 200);
  });

  await step("a share link works signed out, until it is turned off", async () => {
    await page.goto(`${base}/n/${noteId}`);
    await page.getByRole("button", { name: "Share" }).click();
    await page.getByRole("button", { name: "Create link" }).click();
    const link = await page.getByLabel("Shared link").inputValue();
    const guest = await (await browser.newContext()).newPage();
    assert.equal((await guest.goto(link)).status(), 200);
    await guest.getByRole("heading", { name: "My own heading" }).waitFor();
    await guest.getByText("Diffusion needs no energy").waitFor();
    await guest.getByRole("link", { name: "Make your own notes" }).waitFor();
    if (shots) { await guest.waitForTimeout(1200); await guest.screenshot({ path: `${shots}/shared.png`, fullPage: true }); }
    assert.equal((await guest.request.get(`${base}/api/notes/${noteId}/media`)).status(), 401);
    await page.getByRole("button", { name: "Turn off link" }).click();
    await page.getByRole("button", { name: "Create link" }).waitFor();
    assert.equal((await guest.goto(link)).status(), 404);
    await guest.context().close();
  });

  const file = Buffer.alloc(8 * 1024 * 1024, "abcdefg");
  await step("a failed video resumes without transcribing twice", async () => {
    state.failNotes = 1;
    await page.goto(base);
    await page.locator("input[type=file]").setInputFiles({ name: "lecture.mp4", mimeType: "video/mp4", buffer: file });
    await page.waitForURL("**/n/*");
    await page.getByRole("button", { name: "Try again" }).waitFor();
    await page.getByText("Your transcript is safe").waitFor();
    await shot("failed");
    assert.ok(state.uploads.at(-1).bytes.equals(file), "an 8 MB file arrives intact");
    const count = state.uploads.length;
    await page.getByRole("button", { name: "Try again" }).click();
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    assert.equal(state.uploads.length, count);
    assert.equal(await page.locator("audio").count(), 0, "video is not kept");
  });

  await step("bad files are refused", async () => {
    await page.goto(base);
    await page.locator("input[type=file]").setInputFiles({ name: "cv.pdf", mimeType: "application/pdf", buffer: Buffer.from("x") });
    await page.getByText("isn't audio or video").waitFor();
    await phoneShot("bad-file");
    await page.locator("input[type=file]").setInputFiles({ name: "big.mp3", mimeType: "audio/mpeg", buffer: Buffer.alloc(10 * 1024 * 1024) });
    await page.getByText("Files can be up to 9 MB").waitFor();
    // A gap in the pieces must not be transcribed as if it were complete.
    const { data } = await call("/api/notes", "POST", { source: "audio", title: "gap", mime: "audio/mpeg" });
    await page.evaluate((id) => fetch(`/api/notes/${id}/media?seq=1`, { method: "PUT", body: "x" }), data.id);
    assert.equal((await call(`/api/notes/${data.id}/process`, "POST", {})).status, 409);
    assert.equal((await call(`/api/notes/${data.id}?now`, "DELETE")).status, 200);
    assert.equal((await call(`/api/notes/${data.id}/restore`, "POST")).status, 404, "deleted for good");
    assert.equal((await call("/api/notes", "POST", { source: "audio", title: "x", mime: "text/html" })).status, 400);
  });

  await step("the Record shortcut starts at once, and survives a dropped connection", async () => {
    await page.goto(`${base}/?record=1`);
    await page.getByRole("button", { name: "Pause" }).waitFor();
    await page.waitForTimeout(3500);
    await context.setOffline(true);
    await page.getByRole("button", { name: "Finish and make notes" }).click();
    await page.waitForTimeout(1500);
    await context.setOffline(false);
    await page.waitForURL("**/n/*", { timeout: 20_000 });
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
  });

  await step("paste text", async () => {
    await page.goto(base);
    await page.getByRole("button", { name: "Paste" }).click();
    await page.getByLabel("Text to turn into notes").fill("First idea.\n\nSecond idea.");
    await page.getByRole("button", { name: "Make notes" }).click();
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    await page.emulateMedia({ colorScheme: "dark" });
    await page.goto(base);
    await phoneShot("home-dark");
    await page.goto(`${base}/n/${noteId}`);
    await page.getByRole("tab", { name: "Transcript" }).click();
    await page.waitForTimeout(1200);
    await phoneShot("transcript-dark");
    await page.emulateMedia({ colorScheme: "light" });
  });

  if (billing) {
    await step("the paid plan follows Stripe; free has a limit that is checked before recording", async () => {
      assert.equal(await event("customer.subscription.updated", "cus_ana", "whsec_wrong"), 400);
      const sub = state.subscriptions.cus_ana;
      sub.trial_end = now() + 86400 * 1.5;
      assert.equal(await event("customer.subscription.trial_will_end", "cus_ana"), 200);
      assert.equal(await event("customer.subscription.updated", "cus_ana"), 200);
      await page.goto(base);
      await page.getByText("Your trial ends in 2 days").waitFor();
      await page.getByRole("link", { name: "Keep or cancel" }).click();
      await page.getByRole("button", { name: "Change or cancel plan" }).click();
      await page.waitForURL("**/portal");
      sub.status = "canceled";
      assert.equal(await event("customer.subscription.deleted", "cus_ana"), 200);
      await page.goto(base);
      await page.getByRole("button", { name: "Record", exact: true }).click();
      await page.getByText("all 2 free notes for this month").waitFor();
      await phoneShot("limit");
      await page.getByRole("link", { name: "See Plus" }).click();
      await page.getByRole("button", { name: "Get Plus for $60.00 a year" }).waitFor(); // no second trial
      await page.getByRole("radio", { name: /Monthly/ }).check();
      await page.getByRole("button", { name: "Get Plus for $8.00 a month" }).click();
      await page.getByRole("link", { name: "Pay" }).click();
      await page.getByRole("heading", { name: "Plus is on" }).waitFor();
      assert.equal(state.stripe.filter((s) => s.call.endsWith("/checkout/sessions")).at(-1).params["subscription_data[trial_period_days]"], undefined);
    });
  }

  const other = await browser.newContext();
  const bo = other.request;
  await step("other accounts can't reach a note", async () => {
    assert.equal((await bo.get(`${base}/api/notes`)).status(), 401);
    assert.equal((await bo.post(`${base}/api/auth`, { data: { mode: "signup", email: "bo@example.com", password: "password1", code: "letmein" } })).status(), 200);
    for (const [method, path] of [["get", ""], ["patch", ""], ["delete", ""], ["get", "/media"], ["put", "/media?seq=0"], ["post", "/share"], ["post", "/process"], ["post", "/study"], ["post", "/translate"], ["post", "/restore"]]) {
      const data = { title: "stolen", kind: "quiz", count: 5, difficulty: "easy", language: "Spanish", target: "notes" };
      const r = await bo[method](`${base}/api/notes/${noteId}${path}`, method === "get" ? {} : { data });
      assert.equal(r.status(), 404, `${method} ${path}`);
    }
    const { note } = (await call(`/api/notes/${noteId}`)).data;
    const r = await bo.post(`${base}/api/review`, { data: { card: note.flashcards[0].id, knew: true, day: new Date().toISOString().slice(0, 10) } });
    assert.equal(r.status(), 404);
  });

  await step("notifications: note ready, one review question a day, trial reminder", async () => {
    const device = createECDH("prime256v1");
    const keys = { p256dh: device.generateKeys("base64url"), auth: randomBytes(16).toString("base64url") };
    const read = (p) => JSON.parse(ece.decrypt(p.body, { version: "aes128gcm", privateKey: device, authSecret: keys.auth }));
    const offset = 12 - new Date().getUTCHours(); // a timezone where it is noon now
    const tz = `Etc/GMT${offset > 0 ? "-" : "+"}${Math.abs(offset)}`;
    const subscribe = (endpoint) => bo.post(`${base}/api/push`, { data: { endpoint, keys, tz } }).then((r) => r.status());
    for (const bad of ["http://fcm.googleapis.com/x", "https://169.254.169.254/latest", "https://fcm.googleapis.com.evil.test/x", "https://fcm.googleapis.com:8443/x"]) assert.equal(await subscribe(bad), 400, bad);
    assert.equal(await subscribe(`https://localhost:${port + 2}/gone`), 200);
    assert.equal(await subscribe(`https://localhost:${port + 2}/device`), 200);
    const { id } = await (await bo.post(`${base}/api/notes`, { data: { source: "text", title: "x", text: "Something to remember." } })).json();
    for (let i = 0; state.pushes.length < 2; i++) { assert.ok(i < 40, "a push arrives"); await new Promise((r) => setTimeout(r, 250)); }
    assert.deepEqual(read(state.pushes[0]), { title: "How cells move things", body: notesAnswer.summary, url: `/n/${id}`, tag: id });
    assert.match(state.pushes[0].headers.authorization, /^vapid /);

    assert.ok((await cron("wrong")).error);
    state.pushes.length = 0;
    assert.equal((await cron()).sent, 1, "the device that is gone was forgotten");
    assert.equal(read(state.pushes[0]).title, "Starter 1");
    assert.equal(read(state.pushes[0]).body, "From How cells move things. 3 cards are ready.");
    assert.equal((await cron()).sent, 0, "only once a day");
    if (billing) {
      await bo.post(`${base}/api/billing/checkout`, { data: { plan: "monthly" } });
      state.subscriptions.cus_bo.trial_end = now() + 86400 * 2;
      await event("checkout.session.completed", "cus_bo");
      assert.equal((await cron()).sent, 1);
      assert.match(read(state.pushes.at(-1)).title, /trial ends in 2 days/);
      assert.equal((await cron()).sent, 0);
    }

    // The real service worker shows it.
    await page.goto(base);
    const cdp = await context.newCDPSession(page);
    const registered = new Promise((r) => cdp.on("ServiceWorker.workerRegistrationUpdated", (e) => e.registrations[0] && r(e.registrations[0].registrationId)));
    await cdp.send("ServiceWorker.enable");
    await page.evaluate(async () => { await navigator.serviceWorker.register("/sw.js"); await navigator.serviceWorker.ready; });
    await cdp.send("ServiceWorker.deliverPushMessage", { origin: base, registrationId: await registered, data: JSON.stringify({ title: "Hi", body: "There", url: "/review", tag: "t" }) });
    await page.waitForFunction(async () => (await (await navigator.serviceWorker.ready).getNotifications()).some((n) => n.title === "Hi" && n.data === "/review"));
  });
  await other.close();

  await step("sync, wrong passwords, and deleting the account", async () => {
    const phone = await browser.newContext();
    const login = (password) => phone.request.post(`${base}/api/auth`, { data: { mode: "login", email: "ana@example.com", password } });
    assert.equal((await login("wrong")).status(), 401);
    assert.equal((await login("correct horse")).status(), 200);
    assert.equal((await (await phone.request.get(`${base}/api/notes`)).json()).notes.length, 4);
    for (let i = 0; i < 10; i++) await login("wrong");
    assert.equal((await login("correct horse")).status(), 429);
    await page.goto(`${base}/account`);
    await page.getByRole("button", { name: "Delete my account" }).click();
    await page.getByLabel("Password").fill("correct horse");
    await page.getByRole("button", { name: "Delete account and notes" }).click();
    await page.getByRole("link", { name: "Get started" }).waitFor();
    assert.equal((await phone.request.get(`${base}/api/notes`)).status(), 401);
    if (billing) assert.equal(state.subscriptions.cus_ana.status, "canceled", "payments stop with the account");
  });

  assert.deepEqual(pageErrors, []);
  console.log("All end-to-end checks passed.");
} catch (e) {
  console.error(e, "\nServer log:\n", log.slice(-3000), pageErrors);
  process.exitCode = 1;
} finally {
  await browser.close();
  app.kill();
  mocks.close();
  pushService.close();
}
