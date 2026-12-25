// Local stand-ins for ElevenLabs, Claude, Stripe and a browser push service, so tests cost nothing. The answers are canned.
import { createServer } from "node:http";
import { createServer as createSecureServer } from "node:https";

export const state = { failNotes: 0, delay: 300, uploads: [], claude: [], stripe: [], pushes: [], subscriptions: {} };

const DAY = 86400;
export const now = () => Math.floor(Date.now() / 1000);
const subscription = (customer, trialDays) => ({
  id: `sub_${customer}`, object: "subscription", customer, status: trialDays ? "trialing" : "active", created: now(),
  trial_end: trialDays ? now() + trialDays * DAY : null, cancel_at: null, cancel_at_period_end: false, items: { data: [{ current_period_end: now() + 30 * DAY }] },
});

function stripe(req, res, json, raw, port) {
  const url = new URL(req.url, "http://x");
  const params = Object.fromEntries(new URLSearchParams(raw.toString()));
  const id = url.pathname.split("/")[3];
  state.stripe.push({ call: `${req.method} ${url.pathname}`, params });
  if (url.pathname.startsWith("/v1/prices/")) return json(200, { id, object: "price", currency: "usd", unit_amount: id === "price_y" ? 6000 : 800 });
  if (url.pathname === "/v1/customers") return json(200, { id: `cus_${params.email.split("@")[0]}`, object: "customer" });
  if (url.pathname === "/v1/checkout/sessions") {
    state.subscriptions[params.customer] = subscription(params.customer, Number(params["subscription_data[trial_period_days]"]));
    const back = params.success_url.replace("{CHECKOUT_SESSION_ID}", "cs_1");
    return json(200, { id: "cs_1", object: "checkout.session", url: `http://127.0.0.1:${port}/pay?back=${encodeURIComponent(back)}` });
  }
  if (url.pathname === "/v1/subscriptions") return json(200, { object: "list", has_more: false, data: [state.subscriptions[url.searchParams.get("customer")]].filter(Boolean) });
  if (req.method === "DELETE") {
    const sub = Object.values(state.subscriptions).find((s) => s.id === id);
    sub.status = "canceled";
    return json(200, sub);
  }
  if (url.pathname === "/v1/billing_portal/sessions") return json(200, { object: "billing_portal.session", url: `http://127.0.0.1:${port}/portal` });
  json(404, { error: { message: `no mock for ${url.pathname}` } });
}

const words = (text, speaker, at) =>
  text.split(" ").flatMap((w, i) => [
    ...(i ? [{ text: " ", type: "spacing", start: at, end: at, speaker_id: speaker, logprob: 0 }] : []),
    { text: w, type: "word", start: at + i * 0.3, end: at + i * 0.3 + 0.25, speaker_id: speaker, logprob: 0 },
  ]);

const answers = {
  notes: {
    title: "How cells move things",
    summary: "Small molecules cross the membrane freely, while ions need a channel. Moving anything against its gradient costs energy.",
    notes: "## Passive transport\n\n- **Diffusion** needs no energy\n- Ions need a **channel**\n\n## Active transport\n\n| Cue | Notes |\n|---|---|\n| What pays for it? | **ATP** |\n\n<script>window.hacked = 1</script>",
    action_items: ["Read chapter 7 before Thursday"],
    margin: [
      { paragraph: 1, quote: "cross the membrane freely", note: "Diffusion needs no energy" },
      { paragraph: 3, quote: "words nobody said", note: "Ions need help" },
      { paragraph: 99, quote: "nothing", note: "Points nowhere" },
    ],
    cards: [1, 2, 3].map((n) => ({ front: `Starter ${n}`, back: `Answer ${n}` })),
  },
  cards: { cards: [1, 2, 3].map((n) => ({ front: `Front ${n}`, back: `Back ${n}` })) },
  questions: { questions: [1, 2, 3].map((n) => ({ question: `Question ${n}?`, correct: `Right ${n}`, wrong: ["Wrong a", "Wrong b", "Wrong c"], explanation: `Because ${n}.` })) },
};

export const notesAnswer = answers.notes;

export function startMocks(port) {
  const server = createServer(async (req, res) => {
    const parts = [];
    for await (const p of req) parts.push(p);
    const raw = Buffer.concat(parts);
    const json = (status, data) => res.writeHead(status, { "Content-Type": "application/json" }).end(JSON.stringify(data));

    if (req.url.startsWith("/v1/speech-to-text")) {
      const form = await new Response(raw, { headers: { "Content-Type": req.headers["content-type"] } }).formData();
      const file = form.get("file");
      if (req.headers["xi-api-key"] !== "test" || form.get("model_id") !== "scribe_v2" || !file) return json(422, { detail: "bad request" });
      state.uploads.push({ type: file.type, name: file.name, bytes: Buffer.from(await file.arrayBuffer()) });
      return json(200, {
        language_code: "eng", language_probability: 1, text: "", audio_duration_secs: 6,
        words: [...words("Small molecules cross the membrane freely.", "speaker_0", 0), ...words("What about ions?", "speaker_1", 3), ...words("They need a channel.", "speaker_0", 4.5)],
      });
    }

    if (req.url.startsWith("/v1/messages")) {
      const body = JSON.parse(raw);
      state.claude.push(body);
      const props = body.output_config?.format?.schema?.properties;
      if (props?.notes && state.failNotes-- > 0) return json(400, { type: "error", error: { type: "invalid_request_error", message: "test failure" } });
      const text = props ? JSON.stringify(props.notes ? answers.notes : props.cards ? answers.cards : answers.questions) : "## Transporte pasivo\n\nHola.";
      await new Promise((r) => setTimeout(r, state.delay));
      res.writeHead(200, { "Content-Type": "text/event-stream" });
      const send = (type, data) => res.write(`event: ${type}\ndata: ${JSON.stringify({ type, ...data })}\n\n`);
      send("message_start", { message: { id: "msg_1", type: "message", role: "assistant", model: body.model, content: [], stop_reason: null, stop_sequence: null, usage: { input_tokens: 1, output_tokens: 1 } } });
      send("content_block_start", { index: 0, content_block: { type: "text", text: "" } });
      send("content_block_delta", { index: 0, delta: { type: "text_delta", text } });
      send("content_block_stop", { index: 0 });
      send("message_delta", { delta: { stop_reason: "end_turn", stop_sequence: null }, usage: { output_tokens: 1 } });
      send("message_stop", {});
      return res.end();
    }
    if (req.url.startsWith("/pay")) return res.writeHead(200, { "Content-Type": "text/html" }).end(`<a href="${new URL(req.url, "http://x").searchParams.get("back")}">Pay</a>`);
    if (req.url.startsWith("/portal")) return res.writeHead(200, { "Content-Type": "text/html" }).end("Portal");
    if (req.url.startsWith("/v1/")) return stripe(req, res, json, raw, port);
    json(404, {});
  });
  return new Promise((r) => server.listen(port, "127.0.0.1", () => r(server)));
}

export function startPushService(port, tls) {
  const server = createSecureServer(tls, async (req, res) => {
    const parts = [];
    for await (const p of req) parts.push(p);
    state.pushes.push({ headers: req.headers, body: Buffer.concat(parts) });
    res.writeHead(req.url === "/gone" ? 410 : 201).end();
  });
  return new Promise((r) => server.listen(port, "localhost", () => r(server)));
}
