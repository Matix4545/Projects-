# Sidenote

Record a lecture or meeting, upload audio or video, or paste text. Sidenote makes a transcript with speakers and
timestamps, marks the words that matter with a short note in the margin, and writes clean notes in four styles, a to-do
list, flashcards, a quiz and translations into 70+ languages. Cards come back in a short daily review. Notes sync through
your account and can be shared with a link.

Read [DESIGN.md](DESIGN.md) before changing a screen.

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

4. Optional: turn on notifications and a paid plan, below.

Recording from a phone needs `https`, which Vercel provides. In the phone's browser menu, "Add to Home Screen" installs it.

## Notifications (optional)

Run `npx web-push generate-vapid-keys` and set `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` and `CRON_SECRET`.
People can then turn on "your notes are ready", one review question a day and a reminder before a trial ends. `vercel.json`
runs the reminders twice a day; each person gets at most one a day, in their daytime. On iPhone, notifications only work
after adding Sidenote to the home screen.

## Paid plan (optional)

Without the four `STRIPE_` settings everything is free and unlimited. With them, free accounts get `FREE_NOTES_PER_MONTH` new
notes and Plus has no monthly limit, with a 7-day trial. `DAILY_AI_LIMIT` applies to everyone.

1. In a Stripe sandbox, create one product, Plus, with a yearly and a monthly price in the same currency.
2. Create a restricted key with write access to Customers, Checkout Sessions, Subscriptions and Customer portal, and read
   access to Prices.
3. Add a webhook to `https://your-site/api/billing/webhook` for `checkout.session.completed`,
   `checkout.session.async_payment_succeeded`, `customer.subscription.created`, `customer.subscription.updated`,
   `customer.subscription.deleted`, `invoice.paid` and `invoice.payment_failed`.
4. Turn on the customer portal, with cancelling and switching between the two prices, and limit customers to one subscription
   in the Checkout settings.
5. Try it with a test card, then repeat with live keys. Stripe Tax is not switched on: register where you owe tax first.

## Good to know

- Deleted notes can be undone right away and are erased after 7 days. Discarded recordings are erased immediately.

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

The end-to-end tests use local stand-ins for the AI services, Stripe and push (`tests/mock-services.mjs`), so they are free.
`E2E_BILLING=off` tests the app without a paid plan.
