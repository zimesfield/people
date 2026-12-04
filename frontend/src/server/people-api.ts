import "server-only";
import { z } from "zod";
import { IntegrationError, requireConfig } from "./config";
import { readSession, replace, type Tenant } from "./session";

type Snapshot = Awaited<ReturnType<typeof readSession>>;
const membership = z.object({
  tenantId: z.string(),
  tenantName: z.string(),
  permissions: z.array(z.string()),
});
type Membership = z.infer<typeof membership>;
const tenant = (value: Membership): Tenant => ({
  id: value.tenantId,
  name: value.tenantName,
  permissions: value.permissions,
});
const person = z.object({
  id: z.string(),
  firstName: z.string(),
  lastName: z.string(),
  workEmail: z.string().nullable(),
  status: z.string(),
});
const employment = z.object({
  id: z.string(),
  personId: z.string(),
  organisationId: z.string(),
  startDate: z.iso.date(),
  endDate: z.iso.date().nullable(),
  status: z.string(),
});

async function api<T>(
  path: string,
  schema: z.ZodType<T>,
  current: Snapshot,
  signal: AbortSignal,
  options?: { selection: string } | { scoped: true },
) {
  const settings = requireConfig();
  const headers = new Headers({
    Accept: "application/json",
    Authorization: "Bearer " + current.session.accessToken,
  });
  if (options && "scoped" in options) {
    if (!current.session.tenant) throw new IntegrationError("CONFLICT");
    headers.set("X-Tenant-ID", current.session.tenant.id);
  }
  const selection =
    options && "selection" in options ? options.selection : undefined;
  if (selection) headers.set("Content-Type", "application/json");
  try {
    const response = await fetch(new URL(path, settings.PEOPLE_API_BASE_URL), {
      headers,
      signal,
      cache: "no-store",
      redirect: "error",
      method: selection ? "POST" : "GET",
      body: selection ? JSON.stringify({ tenantId: selection }) : undefined,
    });
    const header = response.headers.get("x-request-id");
    const requestId =
      header && /^[A-Za-z0-9_-]{1,80}$/.test(header) ? header : undefined;
    if (!response.ok) {
      const code =
        response.status === 401
          ? "UNAUTHENTICATED"
          : response.status === 403
            ? "FORBIDDEN"
            : selection && response.status === 400
              ? "BAD_INPUT"
              : "UNAVAILABLE";
      throw new IntegrationError(code, requestId);
    }
    return { value: schema.parse(await response.json()), requestId };
  } catch (error) {
    throw error instanceof IntegrationError
      ? error
      : new IntegrationError("UNAVAILABLE");
  }
}

export function checkRevision(current: Snapshot, revision: number) {
  if (
    current.session.revision !== revision ||
    current.session.pending?.kind === "tenant"
  ) {
    throw new IntegrationError("CONFLICT");
  }
}

export async function memberships(current: Snapshot, signal: AbortSignal) {
  const tenants = (
    await api("/api/v1/me/tenants", z.array(membership), current, signal)
  ).value.map(tenant);
  const latest = await readSession();
  checkRevision(latest, current.session.revision);
  const selected = tenants.find(
    (item) => item.id === latest.session.tenant?.id,
  );
  if (!selected && latest.session.tenant) {
    const cleared = await replace(latest, {
      ...latest.session,
      tenant: undefined,
      revision: latest.session.revision + 1,
    });
    if (!cleared) throw new IntegrationError("CONFLICT");
    return {
      tenants,
      selection: null,
      revision: cleared.session.revision,
      csrf: cleared.session.csrf,
    };
  }
  return {
    tenants,
    selection: selected
      ? { tenant: selected, revision: latest.session.revision }
      : null,
    revision: latest.session.revision,
    csrf: latest.session.csrf,
  };
}

export async function selectTenant(
  current: Snapshot,
  selection: string,
  revision: number,
  signal: AbortSignal,
) {
  checkRevision(current, revision);
  if (!/^[0-7][0-9A-HJKMNP-TV-Z]{25}$/.test(selection))
    throw new IntegrationError("BAD_INPUT");
  const reservation = await replace(current, {
    ...current.session,
    pending: { kind: "tenant", until: Date.now() + 5000 },
  });
  if (!reservation) throw new IntegrationError("CONFLICT");
  try {
    const value = (
      await api("/api/v1/session/tenant", membership, current, signal, {
        selection,
      })
    ).value;
    if (value.tenantId !== selection) throw new IntegrationError("UNAVAILABLE");
    signal.throwIfAborted();
    const saved = await replace(reservation, {
      ...current.session,
      tenant: tenant(value),
      revision: revision + 1,
    });
    if (!saved) throw new IntegrationError("CONFLICT");
    return { tenant: saved.session.tenant, revision: saved.session.revision };
  } catch (error) {
    await replace(reservation, current.session);
    throw error;
  }
}

export async function directory(
  current: Snapshot,
  kind: "people" | "employment",
  args: { page: number; size: number; expectedRevision: number },
  signal: AbortSignal,
) {
  const { page, size, expectedRevision } = args;
  checkRevision(current, expectedRevision);
  const nextOffset = (page + 1) * size;
  if (
    !Number.isInteger(page) ||
    page < 0 ||
    !Number.isInteger(size) ||
    size < 1 ||
    size > 100 ||
    nextOffset > 2147483647
  ) {
    throw new IntegrationError("BAD_INPUT");
  }
  const path =
    "/api/v1/tenants/" + (kind === "people" ? "people" : "employments");
  const schema = z.array(kind === "people" ? person : employment);
  try {
    const result = await api(
      path + "?page=" + page + "&size=" + size,
      schema,
      current,
      signal,
      { scoped: true },
    );
    const hasNext =
      result.value.length === size &&
      (
        await api(
          path + "?page=" + nextOffset + "&size=1",
          schema,
          current,
          signal,
          { scoped: true },
        )
      ).value.length > 0;
    const latest = await readSession();
    checkRevision(latest, expectedRevision);
    if (latest.session.tenant?.id !== current.session.tenant?.id)
      throw new IntegrationError("CONFLICT");
    return {
      data: { items: result.value, hasNext, page, revision: expectedRevision },
      requestId: result.requestId,
    };
  } catch (error) {
    if (error instanceof IntegrationError && error.code === "FORBIDDEN") {
      await memberships(current, signal);
    }
    throw error;
  }
}
