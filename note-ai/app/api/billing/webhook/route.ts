import type Stripe from "stripe";
import { stripe, syncCustomer } from "@/lib/billing";
import { handle, HttpError } from "@/lib/http";

const HANDLED = [
  "checkout.session.completed", "checkout.session.async_payment_succeeded", "customer.subscription.created",
  "customer.subscription.updated", "customer.subscription.deleted", "invoice.paid", "invoice.payment_failed",
];

export const POST = handle(async (req) => {
  let event: Stripe.Event;
  try {
    event = stripe().webhooks.constructEvent(await req.text(), req.headers.get("stripe-signature") ?? "", process.env.STRIPE_WEBHOOK_SECRET!);
  } catch (e) {
    if (e instanceof HttpError) throw e;
    throw new HttpError(400, "Bad signature.");
  }
  if (HANDLED.includes(event.type)) {
    // Events can arrive late or out of order, so read the current state instead of trusting the event's copy.
    const { customer } = event.data.object as { customer?: string | { id: string } | null };
    if (customer) await syncCustomer(typeof customer === "string" ? customer : customer.id);
  }
  return Response.json({ received: true });
});
