import type { MarginNote, Segment, Style, Use } from "./types";

type Sample = { label: string; hint: string; style: Style; segments: Segment[]; margin: MarginNote[]; card: { front: string; back: string } };

const said = (start: number, text: string, speaker: string | null = null): Segment => ({ start, speaker, text });

/** Written by hand for the landing page and onboarding, and labelled as samples there. */
export const SAMPLES: Record<Use, Sample> = {
  lectures: {
    label: "Lectures and classes",
    hint: "Notes, flashcards and a quiz before the exam",
    style: "outline",
    segments: [
      said(724, "So the membrane isn't a wall, it's more of a doorman. Small, uncharged molecules walk straight through. Ions need a channel."),
      said(761, "And if the cell wants to push sodium out, against the gradient, it has to pay for that in ATP."),
      said(800, "That one will be on the exam, so read chapter 7 before Thursday."),
    ],
    margin: [
      { segment: 0, quote: "Small, uncharged molecules walk straight through.", note: "Passive diffusion: no energy, no protein" },
      { segment: 1, quote: "it has to pay for that in ATP.", note: "Active transport costs ATP" },
      { segment: 2, quote: "read chapter 7 before Thursday.", note: "To do: chapter 7 by Thursday" },
    ],
    card: { front: "What does a cell pay with to move sodium against its gradient?", back: "ATP. That's what makes it active transport." },
  },
  meetings: {
    label: "Meetings and interviews",
    hint: "Decisions, owners and what was actually said",
    style: "detailed",
    segments: [
      said(312, "If we launch on the 4th, support is alone over the long weekend.", "Speaker 1"),
      said(329, "Then let's move it. Tuesday the 8th, everyone's back.", "Speaker 2"),
      said(341, "Fine by me. I'll tell the design team today.", "Speaker 1"),
    ],
    margin: [
      { segment: 0, quote: "support is alone over the long weekend.", note: "Why the date moved" },
      { segment: 1, quote: "Tuesday the 8th", note: "Decided: launch on the 8th" },
      { segment: 2, quote: "I'll tell the design team today.", note: "Speaker 1 tells design, today" },
    ],
    card: { front: "Why did the launch move to the 8th?", back: "On the 4th, support would have been alone over the long weekend." },
  },
  ideas: {
    label: "My own thoughts",
    hint: "Say it out loud, find it again later",
    style: "simple",
    segments: [
      said(4, "Okay, idea for the workshop. Nobody remembers slides. What if they build the thing in the first ten minutes, badly, and then we fix it together?"),
      said(27, "I'd need kits for about twenty people. Ask Marta if the old ones are still in the studio."),
    ],
    margin: [
      { segment: 0, quote: "build the thing in the first ten minutes, badly, and then we fix it together", note: "The core idea: build first, teach second" },
      { segment: 1, quote: "Ask Marta if the old ones are still in the studio.", note: "To do: ask Marta about the kits" },
    ],
    card: { front: "What's the twist in the workshop idea?", back: "People build it badly in the first ten minutes, then fix it together." },
  },
};
