import "server-only";
import { mkdirSync } from "node:fs";
import { SCHEMA } from "./schema";

type Row = Record<string, unknown>;
type Db = { query: <T = Row>(text: string, params?: unknown[]) => Promise<T[]> };

// One connection per process, also across hot reloads in development.
const holder = globalThis as unknown as { __sidenoteDb?: Promise<Db> };

async function connect(): Promise<Db> {
  const url = process.env.DATABASE_URL;
  if (url) {
    const { Pool } = await import("pg");
    const ca = process.env.DATABASE_CA_CERT?.replaceAll("\\n", "\n");
    // pg lets ssl settings in the URL override the ssl option, so drop them when a CA is given.
    const connectionString = ca ? url.replace(/([?&])sslmode=[^&]*&?/, "$1").replace(/[?&]$/, "") : url;
    const pool = new Pool({ connectionString, max: 5, ssl: ca ? { ca } : undefined });
    pool.on("error", (e) => console.error("Postgres connection error:", e.message));
    await pool.query(SCHEMA);
    return { query: async <T,>(text: string, params?: unknown[]) => (await pool.query(text, params)).rows as T[] };
  }
  if (process.env.VERCEL) throw new Error("DATABASE_URL is not set. A hosted copy needs a Postgres database.");
  const { PGlite } = await import("@electric-sql/pglite");
  const dir = process.env.LOCAL_DATA_DIR || ".data";
  mkdirSync(/* turbopackIgnore: true */ dir, { recursive: true });
  const lite = await PGlite.create(`${dir}/db`);
  await lite.exec(SCHEMA);
  return { query: async <T,>(text: string, params?: unknown[]) => (await lite.query<T>(text, params)).rows };
}

export async function query<T = Row>(text: string, params?: unknown[]): Promise<T[]> {
  holder.__sidenoteDb ??= connect().catch((e) => {
    holder.__sidenoteDb = undefined; // let the next request try again
    throw e;
  });
  return (await holder.__sidenoteDb).query<T>(text, params);
}

export async function one<T = Row>(text: string, params?: unknown[]): Promise<T | undefined> {
  return (await query<T>(text, params))[0];
}
