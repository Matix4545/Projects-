import { requireUser } from "@/lib/auth";
import { stripe } from "@/lib/billing";
import { handle, HttpError } from "@/lib/http";

export const POST = handle(async (req) => {
  const user = await requireUser();
  if (!user.stripe_customer) throw new HttpError(404, "There's no plan to manage yet.");
  const origin = process.env.APP_URL || new URL(req.url).origin;
  const { url } = await stripe().billingPortal.sessions.create({ customer: user.stripe_customer, return_url: `${origin}/account` });
  return Response.json({ url });
});
