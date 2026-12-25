# Sidenote

Record a lecture or meeting, upload audio or video, or paste text. Sidenote makes a transcript with speakers and
timestamps, clean notes in four styles, a to-do list, flashcards, a quiz, and translations into 70+ languages. Notes sync
through your account and can be shared with a link.

This is a separate app from the one in the repository root. It has its own dependencies and is deployed on its own.

## Run it on your computer

You need Node.js 22.18 or newer.

```bash
cd note-ai
npm install
cp .env.example .env.local   # then fill in the two keys
npm run dev
```

Open <http://localhost:3000>. The two keys are:

- `ELEVENLABS_API_KEY`: speech to text (<https://elevenlabs.io/app/settings/api-keys>)
- `ANTHROPIC_API_KEY`: notes, study tools and translation (<https://platform.claude.com>)

Both services charge for use. Without `DATABASE_URL`, everything is stored in the `.data` folder.

## Put it online (Vercel)

1. Create a Postgres database (Neon works as is; for Supabase also set `DATABASE_CA_CERT` to its CA certificate). The
   tables are created on first use.
2. Import the repository in Vercel as a **new project** and set **Root Directory** to `note-ai`.
3. Add the variables from `.env.example`. Set `SIGNUP_CODE`, or anyone who finds the site can use your API credit.

Recording from a phone needs `https`, which Vercel provides. In the phone's browser menu, "Add to Home Screen" installs it.

## Good to know

- Transcribing and writing must finish within 5 minutes per run on Vercel. If it's cut off, the note offers a retry that
  continues from the last finished step.
- Audio is stored in the database, about 20 MB per recorded hour. Video is deleted once it has been transcribed.
- Audio goes to ElevenLabs and transcripts go to Anthropic. The Claude model used keeps requests for 30 days.
- There is no password reset, because that needs an email service.

## Tests

```bash
npm test                          # unit tests
npm run build && npm run test:e2e # whole app in Chromium with a fake microphone; needs Playwright
```

The end-to-end tests use local stand-ins for both AI services (`tests/mock-services.mjs`), so they are free.
