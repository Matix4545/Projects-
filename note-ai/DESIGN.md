# Sidenote design file

Read this before changing any screen.

**Genre: Quiet.** Neutral surfaces, one accent, type does the work, big numbers with small labels.

**The gap.** AI note apps hand over a finished summary you have to trust. Reviews of the category complain most about lost
recordings, inaccurate notes and free plans too small to use. So: audio is saved while you speak, every margin note points
at the exact words it came from, and the free plan has all features.

**Signature moment (the only one).** The marked-up transcript: the highlighter sweeps over the words that matter, with a
short note beside each in the margin. The landing page, onboarding sample and Transcript tab all use `MarginTranscript`.
Everything else stays familiar.

| Token | Rule |
|---|---|
| Accent | `--marker`, highlighter yellow. Only for highlights, the record button, progress and the selected state |
| Primary button | Ink on paper, one per screen. Red is for errors and destructive actions only |
| Type | Schibsted Grotesk only. Sizes 0.85, 1, 1.15, 1.9, 4rem |
| Spacing | Multiples of 0.25rem; screen padding 1.25rem |
| Radius | 10px for surfaces and controls, full for the record button |
| Icons | `Icon.tsx`: 24px grid, 1.75 stroke, no fills |
| Motion | Only the highlighter sweep and sheets. Off with reduced motion |

**Voice.** Plain, specific, on the person's side. Say what happened, what is safe, and what to do next. No exclamation
marks, no guilt.

**Rules**
- Home has one main action: Record, one tap, in the thumb zone. Defaults come from the person's earlier choices.
- One reviewed card keeps the day. A lost streak is never shown as a loss.
- Nothing ends in a dead end: empty, finished and failed screens name the next step.
- Destructive actions can be undone. Deleted notes stay for 7 days; a rewrite keeps the previous version.
- Win messages vary, but only ever state something true about the session.

**Paid plan**
- Shown during onboarding before the account form, and when the monthly free notes run out. "Continue free" is always visible.
- Prices come from Stripe. Yearly shows its real total next to the monthly equivalent.
- The trial timeline only promises what the app does. No countdowns, invented reviews or hidden exits.

**Surfaces outside the app.** A web app can't add a home screen widget. The nearest thing is the installed icon's
"Record" shortcut (Android and desktop). Notifications: "Your notes are ready", one daily review reminder that quotes a real
card, and the trial reminder.
