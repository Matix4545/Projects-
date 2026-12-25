// Drives the built app in Chromium with a fake microphone. Run `npm run build` first; needs Playwright.
// Set E2E_DATABASE_URL to an empty Postgres database to test against Postgres instead of the local one.
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { rmSync } from "node:fs";
import { createRequire } from "node:module";
import { startMocks, state } from "./mock-services.mjs";

const { chromium } = createRequire(import.meta.url)("playwright");
const port = Number(process.env.E2E_PORT || 3987);
const base = `http://localhost:${port}`;
const shots = process.env.E2E_SHOTS;
const dir = `.e2e/${port}`;
rmSync(dir, { recursive: true, force: true });

const mocks = await startMocks(port + 1);
const app = spawn(process.execPath, ["node_modules/next/dist/bin/next", "start", "-p", String(port)], {
  stdio: ["ignore", "ignore", "pipe"],
  env: {
    ...process.env, DATABASE_URL: process.env.E2E_DATABASE_URL || "", LOCAL_DATA_DIR: dir, MAX_UPLOAD_MB: "9", SIGNUP_CODE: "letmein",
    ELEVENLABS_API_KEY: "test", ELEVENLABS_BASE_URL: `http://127.0.0.1:${port + 1}`, ANTHROPIC_API_KEY: "test", ANTHROPIC_BASE_URL: `http://127.0.0.1:${port + 1}`,
  },
});
let log = "";
app.stderr.on("data", (d) => (log += d));

const browser = await chromium.launch({ args: ["--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream"] });
const step = async (name, fn) => { const t = Date.now(); await fn(); console.log(`ok  ${name} (${Date.now() - t} ms)`); };
const pageErrors = [];

try {
  for (let i = 0; ; i++) {
    if (await fetch(base).then((r) => r.ok, () => false)) break;
    if (i > 60) throw new Error("The app did not start");
    await new Promise((r) => setTimeout(r, 250));
  }
  const context = await browser.newContext({ permissions: ["microphone", "clipboard-read", "clipboard-write"], viewport: { width: 1100, height: 850 } });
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

  await step("sign up needs the invite code, then works", async () => {
    await page.goto(base);
    await shot("landing");
    await page.getByRole("link", { name: "Create an account" }).click();
    await page.getByLabel("Email").fill("Ana@example.com");
    await page.getByLabel("Password").fill("correct horse");
    await page.getByLabel("Invite code").fill("nope");
    await page.getByRole("button", { name: "Create account" }).click();
    await page.getByText("That invite code isn't right.").waitFor();
    await page.getByLabel("Invite code").fill("letmein");
    await page.getByRole("button", { name: "Create account" }).click();
    await page.getByText("Nothing here yet").waitFor();
  });

  await step("record with pause, transcribe, write notes", async () => {
    await page.getByLabel("Notes style").selectOption("cornell");
    await page.getByRole("button", { name: "Start recording" }).click();
    await page.getByRole("button", { name: "Pause" }).waitFor();
    await page.waitForTimeout(6500); // long enough for a piece to upload mid-recording
    const mid = await call("/api/notes");
    assert.equal((await call(`/api/notes/${mid.data.notes[0].id}`)).data.note.has_media, true, "audio reaches the server while recording");
    await shot("recording");
    await page.getByRole("button", { name: "Pause" }).click();
    await page.getByRole("button", { name: "Resume" }).click();
    await page.getByRole("button", { name: "Finish and make notes" }).click();
    await page.waitForURL("**/n/*");
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    assert.equal(await page.getByLabel("Title").inputValue(), "How cells move things");
    noteId = page.url().split("/").pop();
    const up = state.uploads.at(-1);
    assert.equal(up.bytes.readUInt32BE(0), 0x1a45dfa3, "a valid WebM file was put back together");
    assert.match(up.type, /^audio\/webm/);
    const sent = state.claude.at(-1);
    assert.match(sent.messages[0].content[0].text, /\[0:03\] Speaker 2: What about ions\?/);
    assert.match(sent.messages[0].content[1].text, /Cornell/);
    assert.equal(await page.evaluate(() => window.hacked), undefined);
    await shot("note");
  });

  await step("play audio from a timestamp", async () => {
    await page.getByRole("tab", { name: "Transcript" }).click();
    await page.getByRole("button", { name: "Play from 0:04" }).click();
    await page.waitForFunction(() => document.querySelector("audio").currentTime > 4.2);
    assert.match(await page.locator(".transcript .now").innerText(), /They need a channel/);
    await shot("transcript");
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

  await step("flashcards: missed cards return", async () => {
    await page.getByRole("tab", { name: "Flashcards" }).click();
    await page.getByLabel("Focus on").fill("ions");
    await page.getByRole("button", { name: "Make flashcards" }).click();
    await page.getByText("Front 1").waitFor();
    assert.match(state.claude.at(-1).messages[0].content[1].text, /"ions"/);
    await page.getByRole("button", { name: "Show answer" }).click();
    await page.getByRole("button", { name: "Show it again later" }).click();
    for (const n of [2, 3, 1]) {
      await page.getByText(`Front ${n}`).waitFor();
      await page.getByRole("button", { name: "Show answer" }).click();
      if (n === 2) await shot("flashcards");
      await page.getByRole("button", { name: "I knew it" }).click();
    }
    await page.getByText("All 3 cards learned").waitFor();
  });

  await step("quiz scores answers", async () => {
    await page.getByRole("tab", { name: "Quiz" }).click();
    await page.getByRole("button", { name: "Make a quiz" }).click();
    await page.getByRole("button", { name: "Right 1" }).click();
    await page.getByRole("button", { name: "Wrong a" }).nth(1).click();
    await page.getByRole("button", { name: "Right 3" }).click();
    await page.getByText("Final score: 2 of 3").waitFor();
    await shot("quiz");
  });

  await step("translate", async () => {
    await page.getByRole("tab", { name: "Translate" }).click();
    await page.getByRole("button", { name: "Translate", exact: true }).click();
    await page.getByRole("heading", { name: "Transporte pasivo" }).waitFor();
  });

  await step("edit, rename, and find by transcript text", async () => {
    await page.getByRole("tab", { name: "Notes" }).click();
    await page.getByRole("button", { name: "Edit notes" }).click();
    await page.getByLabel("Notes, in Markdown").fill("## My own heading");
    await page.getByRole("button", { name: "Save" }).click();
    await page.getByRole("heading", { name: "My own heading" }).waitFor();
    await page.getByLabel("Title").fill("Biology 101");
    await page.getByLabel("Title").press("Enter");
    await page.waitForTimeout(400);
    await page.goto(base);
    await page.getByPlaceholder("Search notes").fill("need a channel");
    await page.getByText("Biology 101").waitFor();
    await page.getByPlaceholder("Search notes").fill("100%");
    await page.getByText("Nothing matches").waitFor();
  });

  await step("a share link works signed out, until it is turned off", async () => {
    await page.goto(`${base}/n/${noteId}`);
    await page.getByRole("button", { name: "Share" }).click();
    await page.getByRole("button", { name: "Create link" }).click();
    const link = await page.getByLabel("Shared link").inputValue();
    const guest = await (await browser.newContext()).newPage();
    assert.equal((await guest.goto(link)).status(), 200);
    await guest.getByRole("heading", { name: "My own heading" }).waitFor();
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
    await page.getByRole("button", { name: "Upload", exact: true }).click();
    await page.locator("input[type=file]").setInputFiles({ name: "lecture.mp4", mimeType: "video/mp4", buffer: file });
    await page.waitForURL("**/n/*");
    await page.getByRole("button", { name: "Retry" }).waitFor();
    assert.ok(state.uploads.at(-1).bytes.equals(file), "an 8 MB file arrives intact");
    const count = state.uploads.length;
    await page.getByRole("button", { name: "Retry" }).click();
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    assert.equal(state.uploads.length, count);
    assert.equal(await page.locator("audio").count(), 0, "video is not kept");
  });

  await step("bad files are refused", async () => {
    await page.goto(base);
    await page.getByRole("button", { name: "Upload", exact: true }).click();
    await page.locator("input[type=file]").setInputFiles({ name: "cv.pdf", mimeType: "application/pdf", buffer: Buffer.from("x") });
    await page.getByText("That isn't an audio or video file").waitFor();
    await page.locator("input[type=file]").setInputFiles({ name: "big.mp3", mimeType: "audio/mpeg", buffer: Buffer.alloc(10 * 1024 * 1024) });
    await page.getByText("Files can be up to 9 MB").waitFor();
    // A gap in the pieces must not be transcribed as if it were complete.
    const { data } = await call("/api/notes", "POST", { source: "audio", title: "gap", mime: "audio/mpeg", style: "outline" });
    await page.evaluate((id) => fetch(`/api/notes/${id}/media?seq=1`, { method: "PUT", body: "x" }), data.id);
    assert.equal((await call(`/api/notes/${data.id}/process`, "POST", {})).status, 409);
    assert.equal((await call(`/api/notes/${data.id}`, "DELETE")).status, 200);
    assert.equal((await call("/api/notes", "POST", { source: "audio", title: "x", mime: "text/html", style: "outline" })).status, 400);
  });

  await step("a recording survives a dropped connection", async () => {
    await page.goto(base);
    await page.getByRole("button", { name: "Start recording" }).click();
    await page.getByRole("button", { name: "Pause" }).waitFor();
    await page.waitForTimeout(1500);
    await context.setOffline(true);
    await page.getByRole("button", { name: "Finish and make notes" }).click();
    await page.waitForTimeout(1500);
    await context.setOffline(false);
    await page.waitForURL("**/n/*", { timeout: 20_000 });
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
  });

  await step("paste text", async () => {
    await page.goto(base);
    await page.getByRole("button", { name: "Paste text" }).click();
    await page.getByLabel("Text to turn into notes").fill("First idea.\n\nSecond idea.");
    await page.getByRole("button", { name: "Make notes" }).click();
    await page.getByRole("heading", { name: "Active transport" }).waitFor();
    await page.goto(base);
    await shot("library");
    if (shots) {
      await page.setViewportSize({ width: 390, height: 844 });
      await shot("library-phone");
      await page.goto(`${base}/n/${noteId}`);
      await shot("note-phone");
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), "no sideways scroll");
      await page.emulateMedia({ colorScheme: "dark" });
      await page.goto(base);
      await shot("dark-phone");
    }
  });

  await step("other accounts can't reach a note", async () => {
    const other = await browser.newContext();
    const api = other.request;
    assert.equal((await api.get(`${base}/api/notes`)).status(), 401);
    assert.equal((await api.post(`${base}/api/auth`, { data: { mode: "signup", email: "bo@example.com", password: "password1", code: "letmein" } })).status(), 200);
    for (const [method, path] of [["get", ""], ["patch", ""], ["delete", ""], ["get", "/media"], ["put", "/media?seq=0"], ["post", "/share"], ["post", "/process"], ["post", "/study"], ["post", "/translate"]]) {
      const data = { title: "stolen", kind: "quiz", count: 5, difficulty: "easy", language: "Spanish", target: "notes" };
      const r = await api[method](`${base}/api/notes/${noteId}${path}`, method === "get" ? {} : { data });
      assert.equal(r.status(), 404, `${method} ${path}`);
    }
    await other.close();
  });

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
    await page.getByRole("link", { name: "Create an account" }).waitFor();
    assert.equal((await phone.request.get(`${base}/api/notes`)).status(), 401);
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
}
