import { z } from "zod";
import { requireUser } from "@/lib/auth";
import { checkoutUrl } from "@/lib/billing";
import { body, handle } from "@/lib/http";

export const POST = handle(async (req) => {
  const user = await requireUser();
  const { plan } = await body(req, z.object({ plan: z.enum(["yearly", "monthly"]) }));
  return Response.json({ url: await checkoutUrl(user, plan, process.env.APP_URL || new URL(req.url).origin) });
});
