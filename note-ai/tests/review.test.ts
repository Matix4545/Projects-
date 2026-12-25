import assert from "node:assert/strict";
import { test } from "node:test";
import { nextInterval, streak, winLines } from "../lib/review.ts";
import { checkMargin, highlight } from "../lib/transcript.ts";

test("known cards move further away, up to 90 days", () => {
  const seen = [];
  for (let d = 0, i = 0; i < 7; i++) seen.push((d = nextInterval(d)));
  assert.deepEqual(seen, [1, 3, 7, 16, 35, 90, 90]);
});

test("a streak counts back over month ends and isn't broken before the day is over", () => {
  assert.equal(streak(["2026-03-01", "2026-02-28", "2026-02-27", "2026-02-25"], "2026-03-01"), 3);
  assert.equal(streak(["2026-02-28"], "2026-03-01"), 1);
  assert.equal(streak(["2026-02-27"], "2026-03-01"), 0);
  assert.equal(streak([], "2026-03-01"), 0);
});

test("win lines only say what happened", () => {
  assert.deepEqual(winLines({ known: 1, recovered: 0, longest: 1, streak: 1 }), ["One card a day is enough to keep things from fading."]);
  assert.equal(winLines({ known: 4, recovered: 2, longest: 16, streak: 5 }).length, 4);
});

test("margin notes keep only quotes that were said and paragraphs that exist", () => {
  const segments = [{ start: 0, speaker: null, text: "Ions need a Channel." }, { start: 4, speaker: null, text: "Yes." }];
  assert.deepEqual(
    checkMargin([{ paragraph: 2, quote: "No.", note: "b" }, { paragraph: 1, quote: "a channel", note: "a" }, { paragraph: 0, quote: "", note: "x" }, { paragraph: 3, quote: "", note: "x" }], segments),
    [{ segment: 0, quote: "a Channel", note: "a" }, { segment: 1, quote: null, note: "b" }],
  );
});

test("highlighting never changes the text, even when quotes overlap", () => {
  const text = "one two three four";
  const parts = highlight(text, ["two three", "three four", null, "missing"]);
  assert.equal(parts.map((p) => p.text).join(""), text);
  assert.equal(parts.filter((p) => p.marked).map((p) => p.text).join(""), "two three four");
  assert.deepEqual(highlight("plain", []), [{ text: "plain", marked: false }]);
});
