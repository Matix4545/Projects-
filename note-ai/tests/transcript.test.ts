import assert from "node:assert/strict";
import { test } from "node:test";
import { clock, parseRange, textToSegments, toSegments, transcriptText, type Word } from "../lib/transcript.ts";

const say = (text: string, speaker = "speaker_0", at = 0): Word[] =>
  text.split(" ").flatMap((w, i) => [
    ...(i ? [{ text: " ", type: "spacing", speaker_id: speaker }] : []),
    { text: w, type: "word", start: at + i, end: at + i + 0.5, speaker_id: speaker },
  ]);

test("one speaker gets no label, several do", () => {
  assert.deepEqual(toSegments(say("Hello there.")), [{ start: 0, speaker: null, text: "Hello there." }]);
  const two = toSegments([...say("Hi."), ...say("Hello.", "speaker_7", 5), ...say("Bye.", "speaker_0", 9)]);
  assert.deepEqual(two.map((s) => [s.speaker, s.start, s.text]), [["Speaker 1", 0, "Hi."], ["Speaker 2", 5, "Hello."], ["Speaker 1", 9, "Bye."]]);
});

test("long speech is split at sentence ends and loses no words", () => {
  const text = Array(40).fill("This is one plain sentence.").join(" ");
  const parts = toSegments(say(text));
  assert.ok(parts.length > 2);
  assert.ok(parts.every((p) => p.text.endsWith(".")));
  assert.equal(parts.map((p) => p.text).join(" "), text);
});

test("speech without punctuation still splits", () => {
  const text = Array(400).fill("word").join(" ");
  const parts = toSegments(say(text));
  assert.ok(parts.length > 1);
  assert.equal(parts.map((p) => p.text).join(" "), text);
});

test("languages without spaces are kept as they are", () => {
  const words: Word[] = ["你", "好", "。"].map((text, i) => ({ text, type: "word", start: i, speaker_id: "speaker_0" }));
  assert.equal(toSegments(words)[0].text, "你好。");
});

test("silence and sound effects give nothing", () => {
  assert.deepEqual(toSegments([]), []);
  assert.deepEqual(toSegments([{ text: "(laughter)", type: "audio_event", start: 0 }, { text: " ", type: "spacing" }]), []);
});

test("pasted text is split into paragraphs", () => {
  assert.deepEqual(textToSegments("One\r\ntwo\r\n\r\n\n  Three ").map((s) => s.text), ["One\ntwo", "Three"]);
});

test("clock and transcript text", () => {
  assert.equal(clock(59.9), "0:59");
  assert.equal(clock(3725), "1:02:05");
  assert.equal(transcriptText([{ start: 61, speaker: "Speaker 1", text: "Hi" }]), "[1:01] Speaker 1: Hi");
});

test("range headers", () => {
  assert.equal(parseRange(null, 100), null);
  assert.equal(parseRange("bytes=-", 100), null);
  assert.deepEqual(parseRange("bytes=0-", 100), { start: 0, end: 99 });
  assert.deepEqual(parseRange("bytes=10-500", 100), { start: 10, end: 99 });
  assert.deepEqual(parseRange("bytes=-10", 100), { start: 90, end: 99 });
  assert.equal(parseRange("bytes=100-", 100), "invalid");
});
