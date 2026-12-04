import "server-only";
import { cookies } from "next/headers";
import { timingSafeEqual } from "node:crypto";
import { z } from "zod";
import { IntegrationError, requireConfig } from "./config";
import { refresh } from "./oidc";
import { opaque, randomValue, sessionStore } from "./session-store";

export const sessionCookie = "__Host-people-session";
export const transactionCookie = "__Host-people-oidc";
export const cookieOptions = {
  httpOnly: true,
  secure: true,
  sameSite: "lax",
  path: "/",
} as const;

const tenantSchema = z.object({
  id: z.string().min(1),
  name: z.string(),
  permissions: z.array(z.string()),
});
export type Tenant = z.infer<typeof tenantSchema>;

const tokenSchema = z.object({
  accessToken: z.string().min(1),
  refreshToken: z.string().min(1),
  expiresAt: z.number().int().positive(),
});
type Tokens = z.infer<typeof tokenSchema>;

const sessionSchema = tokenSchema.extend({
  subject: z.string().min(1),
  csrf: z.string().refine(opaque),
  absolute: z.number().int().positive(),
  idle: z.number().int().positive(),
  revision: z.number().int().nonnegative(),
  tenant: tenantSchema.optional(),
  pending: z
    .object({
      kind: z.enum(["refresh", "tenant"]),
      until: z.number().int().nonnegative(),
    })
    .optional(),
});
type Session = z.infer<typeof sessionSchema>;

interface Snapshot {
  id: string;
  raw: string;
  session: Session;
}

export async function createSession(subject: string, tokens: Tokens) {
  const jar = await cookies();
  const prior = jar.get(sessionCookie)?.value;
  if (opaque(prior)) await sessionStore.remove(prior);
  const id = randomValue();
  const settings = requireConfig();
  const now = Date.now();
  const session: Session = {
    ...tokens,
    subject,
    csrf: randomValue(),
    revision: 0,
    absolute: now + settings.PEOPLE_SESSION_MAX_SECONDS * 1000,
    idle: now + settings.PEOPLE_SESSION_IDLE_SECONDS * 1000,
  };
  if (
    !(await sessionStore.replace(
      id,
      null,
      JSON.stringify(session),
      ttl(session),
    ))
  ) {
    throw new IntegrationError("UNAVAILABLE");
  }
  jar.set(sessionCookie, id, {
    ...cookieOptions,
    maxAge: settings.PEOPLE_SESSION_MAX_SECONDS,
  });
}

function ttl(session: Session) {
  return Math.max(1, Math.min(session.idle, session.absolute) - Date.now());
}

export async function readSession(): Promise<Snapshot> {
  requireConfig();
  const id = (await cookies()).get(sessionCookie)?.value;
  if (!opaque(id)) throw new IntegrationError("UNAUTHENTICATED");
  const raw = await sessionStore.read(id);
  if (!raw) throw new IntegrationError("UNAUTHENTICATED");
  const parsed = sessionSchema.safeParse(JSON.parse(raw));
  if (!parsed.success) throw new IntegrationError("UNAUTHENTICATED");
  const session = parsed.data;
  const now = Date.now();
  if (
    Math.min(session.absolute, session.idle) <= now ||
    (session.pending?.kind === "refresh" && session.pending.until <= now)
  ) {
    throw new IntegrationError("UNAUTHENTICATED");
  }
  return { id, raw, session };
}

export async function replace(
  snapshot: Snapshot,
  session: Session,
): Promise<Snapshot | null> {
  if (Math.min(snapshot.session.absolute, snapshot.session.idle) <= Date.now())
    return null;
  const raw = JSON.stringify(session);
  return (await sessionStore.replace(
    snapshot.id,
    snapshot.raw,
    raw,
    ttl(session),
  ))
    ? { id: snapshot.id, raw, session }
    : null;
}

export async function activeSession(
  signal = AbortSignal.timeout(5000),
): Promise<Snapshot> {
  const settings = requireConfig();
  while (!signal.aborted) {
    const current = await readSession();
    const { session } = current;
    const now = Date.now();
    if (session.pending?.kind === "tenant") {
      if (session.pending.until > now) throw new IntegrationError("CONFLICT");
      await replace(current, { ...session, pending: undefined });
      continue;
    }
    if (session.pending?.kind === "refresh") {
      await new Promise((resolve) => setTimeout(resolve, 40));
      continue;
    }
    if (
      session.expiresAt - now >
      settings.PEOPLE_TOKEN_REFRESH_LEEWAY_SECONDS * 1000
    ) {
      if (
        session.idle >=
        now + settings.PEOPLE_SESSION_IDLE_SECONDS * 1000 - 10000
      )
        return current;
      const touched = await replace(current, {
        ...session,
        idle: now + settings.PEOPLE_SESSION_IDLE_SECONDS * 1000,
      });
      if (touched) return touched;
      continue;
    }
    const reserved = await replace(current, {
      ...session,
      pending: { kind: "refresh", until: now + 5000 },
    });
    if (!reserved) continue;
    let tokens: Tokens;
    try {
      tokens = await refresh(session.refreshToken, session.subject);
    } catch (error) {
      // Keep the reservation unusable so a failed or uncertain exchange is never replayed.
      await replace(reserved, {
        ...reserved.session,
        pending: { kind: "refresh", until: 0 },
      });
      throw error instanceof IntegrationError && error.code === "UNAVAILABLE"
        ? error
        : new IntegrationError("UNAUTHENTICATED");
    }
    if (Date.now() >= reserved.session.pending!.until)
      throw new IntegrationError("UNAUTHENTICATED");
    const saved = await replace(reserved, {
      ...session,
      ...tokens,
      idle: Date.now() + settings.PEOPLE_SESSION_IDLE_SECONDS * 1000,
    });
    if (!saved) throw new IntegrationError("UNAUTHENTICATED");
    return saved;
  }
  throw new IntegrationError("UNAVAILABLE");
}

export function checkOrigin(request: Request) {
  if (request.headers.get("origin") !== requireConfig().PEOPLE_WEB_ORIGIN) {
    throw new IntegrationError("FORBIDDEN");
  }
}

export function checkCsrf(value: string | null, session: Session) {
  if (
    !opaque(value ?? undefined) ||
    !timingSafeEqual(Buffer.from(value!), Buffer.from(session.csrf))
  ) {
    throw new IntegrationError("FORBIDDEN");
  }
}
