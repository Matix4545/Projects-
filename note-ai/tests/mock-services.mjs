// Local stand-ins for ElevenLabs and Claude, so tests cost nothing. The answers are canned.
import { createServer } from "node:http";

export const state = { failNotes: 0, uploads: [], claude: [] };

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
  },
  cards: { cards: [1, 2, 3].map((n) => ({ front: `Front ${n}`, back: `Back ${n}` })) },
  questions: { questions: [1, 2, 3].map((n) => ({ question: `Question ${n}?`, correct: `Right ${n}`, wrong: ["Wrong a", "Wrong b", "Wrong c"], explanation: `Because ${n}.` })) },
};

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
      await new Promise((r) => setTimeout(r, 300));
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
    json(404, {});
  });
  return new Promise((r) => server.listen(port, "127.0.0.1", () => r(server)));
}
