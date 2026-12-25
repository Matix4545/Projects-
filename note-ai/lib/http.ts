import "server-only";
import { z } from "zod";

/** An error whose message is safe and useful to show to the person. */
export class HttpError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

type Handler<C> = (req: Request, ctx: C) => Promise<Response>;

export function handle<C>(fn: Handler<C>): Handler<C> {
  return async (req, ctx) => {
    try {
      return await fn(req, ctx);
    } catch (e) {
      if (e instanceof HttpError) return Response.json({ error: e.message }, { status: e.status });
      if (e instanceof z.ZodError) {
        return Response.json({ error: e.issues[0]?.message ?? "That request wasn't valid." }, { status: 400 });
      }
      console.error(e);
      return Response.json({ error: "Something went wrong on our side. Try again." }, { status: 500 });
    }
  };
}

export async function body<T extends z.ZodType>(req: Request, schema: T): Promise<z.infer<T>> {
  // JSON only: browsers can't send it cross-site without permission.
  if (!req.headers.get("content-type")?.startsWith("application/json")) throw new HttpError(415, "Expected JSON.");
  return schema.parse(await req.json().catch(() => null));
}
