// @vitest-environment node
import {
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from "vitest";
import * as jose from "jose";
import { randomUUID } from "node:crypto";
import { execFileSync } from "node:child_process";

const mocks = vi.hoisted(() => ({
  cookies: new Map<string, string>(),
  exchange: vi.fn(),
  jwk: undefined as jose.JWK | undefined,
  refresh: vi.fn(),
  revoke: vi.fn(),
  key: undefined as CryptoKey | undefined,
  redisUrl: process.env.PEOPLE_TEST_REDIS_URL!,
}));
vi.mock("server-only", () => ({}));
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) =>
      mocks.cookies.has(name) ? { value: mocks.cookies.get(name) } : undefined,
    set: (name: string, value: string) => mocks.cookies.set(name, value),
  }),
}));
vi.mock("openid-client", async (original) => {
  const oidc = await original<typeof import("openid-client")>();
  return {
    ...oidc,
    discovery: async (
      _issuer: URL,
      clientId: string,
      metadata: object,
      auth: Parameters<typeof oidc.discovery>[3],
      options: Parameters<typeof oidc.discovery>[4],
    ) => {
      const client = new oidc.Configuration(
        {
          issuer: "https://id.example.test",
          authorization_endpoint: "https://id.example.test/auth",
          token_endpoint: "https://id.example.test/token",
          jwks_uri: "https://id.example.test/jwks",
          id_token_signing_alg_values_supported: ["RS256"],
        },
        clientId,
        metadata,
        auth,
      );
      client[oidc.customFetch] = async (url, init) => {
        if (String(url).endsWith("/jwks"))
          return Response.json({ keys: [mocks.jwk] });
        return mocks.exchange(String(url), init);
      };
      for (const execute of options?.execute ?? []) execute(client);
      return client;
    },
    refreshTokenGrant: mocks.refresh,
    tokenRevocation: mocks.revoke,
    buildEndSessionUrl: () => new URL("https://id.example.test/logout"),
  };
});
vi.mock("jose", async (original) => ({
  ...(await original<typeof import("jose")>()),
  createRemoteJWKSet: () => async () => mocks.key,
}));
vi.mock("@/server/config", async (original) => {
  const real = await original<typeof import("@/server/config")>();
  return {
    ...real,
    requireConfig: () => ({
      ...real.requireConfig(),
      PEOPLE_REDIS_URL: mocks.redisUrl,
    }),
  };
});

import { callback, logout, signIn } from "@/server/auth-routes";
import { graphql } from "@/server/graphql";
import {
  readSession,
  sessionCookie,
  transactionCookie,
} from "@/server/session";
import { sessionStore } from "@/server/session-store";

const origin = "https://people.example.test";
const issuer = "https://id.example.test";
const audience = "fixture-people-api";
const tenantA = "01JH0XKMNNB9W8W7M6YNM9E988";
const tenantB = "01JH0XKMNNB9W8W7M6YNM9E989";
const permission = "employee.read.basic";

let signer: CryptoKey;
let returnedAudience = audience;
let returnedNonce: string | undefined;
let currentNonce = "";
let idIssuer = issuer;
let allowed = [tenantA, tenantB];
let directoryStatus = 200;

async function tokenSet(apiAudience = audience, life = 300) {
  const accessToken = await new jose.SignJWT({})
    .setProtectedHeader({ alg: "RS256" })
    .setIssuer(issuer)
    .setSubject("user")
    .setAudience(apiAudience)
    .setNotBefore("0s")
    .setExpirationTime(life + "s")
    .sign(signer);
  return {
    access_token: accessToken,
    refresh_token: "opaque-refresh",
    token_type: "bearer",
    claims: () => ({ sub: "user" }),
  };
}
function request(path: string, init?: RequestInit) {
  return new Request(origin + path, init);
}
async function login() {
  const started = await signIn();
  expect(started.status).toBe(303);
  const url = new URL(started.headers.get("location")!);
  expect(url.searchParams.get("code_challenge_method")).toBe("S256");
  currentNonce = url.searchParams.get("nonce") ?? "";
  return callback(
    request(
      "/api/auth/callback?code=code&state=" + url.searchParams.get("state"),
    ),
  );
}
function operation(
  id: string,
  variables: object = {},
  csrf?: string,
  extraHeaders?: HeadersInit,
) {
  return graphql(
    request("/api/graphql", {
      method: "POST",
      headers: {
        origin,
        "content-type": "application/json",
        ...(csrf ? { "X-CSRF-Token": csrf } : {}),
        ...extraHeaders,
      },
      body: JSON.stringify({ id, variables }),
    }),
  );
}
async function responseCode(response: Response) {
  return (await response.json()).errors[0].extensions.code;
}
function backendMembership(id: string) {
  return {
    tenantId: id,
    tenantName: id === tenantA ? "First tenant" : "Second tenant",
    permissions: [permission],
    roles: [],
  };
}
async function backend(input: URL | RequestInfo, init?: RequestInit) {
  const url = new URL(String(input));
  const headers = new Headers(init?.headers);
  if (!headers.get("authorization")?.startsWith("Bearer "))
    return new Response(null, { status: 401 });
  if (url.pathname.endsWith("/me/tenants"))
    return Response.json(allowed.map(backendMembership));
  if (url.pathname.endsWith("/session/tenant")) {
    const { tenantId } = JSON.parse(init!.body as string);
    return allowed.includes(tenantId)
      ? Response.json(backendMembership(tenantId))
      : new Response(null, { status: 403 });
  }
  const id = headers.get("x-tenant-id")!;
  if (!allowed.includes(id)) return new Response(null, { status: 403 });
  if (directoryStatus !== 200)
    return new Response(null, {
      status: directoryStatus,
      headers: { "X-Request-ID": "backend-test-id" },
    });
  return Response.json(
    [
      {
        id,
        firstName: id === tenantA ? "First" : "Second",
        lastName: "Person",
        workEmail: null,
        status: "ACTIVE",
      },
    ],
    {
      headers: { "X-Request-ID": "backend-test-id" },
    },
  );
}
async function selected() {
  await login();
  const { csrf } = (await readSession()).session;
  const response = await operation(
    "SelectTenant",
    { tenantId: tenantA, expectedRevision: 0 },
    csrf,
  );
  expect(await response.json()).toMatchObject({
    data: { selectTenant: { revision: 1 } },
  });
  return csrf;
}

beforeAll(async () => {
  if (!mocks.redisUrl)
    throw new Error("Run pnpm test:integration to start isolated Redis");
  const keys = await jose.generateKeyPair("RS256");
  signer = keys.privateKey;
  mocks.key = keys.publicKey;
  mocks.jwk = {
    ...(await jose.exportJWK(keys.publicKey)),
    alg: "RS256",
    kid: "test-key",
    use: "sig",
  };
});
beforeEach(() => {
  mocks.cookies.clear();
  allowed = [tenantA, tenantB];
  directoryStatus = 200;
  returnedAudience = audience;
  returnedNonce = undefined;
  idIssuer = issuer;
  mocks.exchange.mockReset().mockImplementation(async (_url, init) => {
    const form = new URLSearchParams(init.body);
    expect(form.get("code_verifier")).toBeTruthy();
    expect(form.get("code")).toBe("code");
    const idToken = await new jose.SignJWT({
      nonce: returnedNonce ?? currentNonce,
    })
      .setProtectedHeader({ alg: "RS256", kid: "test-key" })
      .setIssuer(idIssuer)
      .setAudience("test-client")
      .setSubject("user")
      .setIssuedAt()
      .setExpirationTime("5m")
      .sign(signer);
    const { access_token, refresh_token, token_type } =
      await tokenSet(returnedAudience);
    return Response.json({
      access_token,
      refresh_token,
      token_type,
      id_token: idToken,
    });
  });
  mocks.refresh.mockReset().mockImplementation(() => tokenSet());
  mocks.revoke.mockReset().mockResolvedValue(undefined);
  Object.assign(process.env, {
    PEOPLE_WEB_INTEGRATION_ENABLED: "true",
    PEOPLE_WEB_ORIGIN: origin,
    PEOPLE_OIDC_ISSUER_URL: issuer,
    PEOPLE_OIDC_JWKS_URL: issuer + "/jwks",
    PEOPLE_OIDC_CLIENT_ID: "test-client",
    PEOPLE_OIDC_CLIENT_SECRET: "test-secret",
    PEOPLE_OIDC_ALLOWED_ALGORITHMS: "RS256",
    PEOPLE_API_AUDIENCE: audience,
    PEOPLE_API_BASE_URL: "https://api.example.test",
    PEOPLE_REDIS_URL: "rediss://unused.example.test",
    PEOPLE_REDIS_KEY_PREFIX: "integration:" + randomUUID(),
  });
  vi.stubGlobal("fetch", vi.fn(backend));
});
afterEach(() => vi.unstubAllGlobals());

describe("isolated Redis and simulated identity/backend HTTP", () => {
  it("rotates a prior session, refuses a reused callback, and destroys the session on logout", async () => {
    expect((await login()).headers.get("location")).toBe(origin + "/");
    const first = mocks.cookies.get(sessionCookie)!;
    expect((await login()).headers.get("location")).toBe(origin + "/");
    expect(mocks.cookies.get(sessionCookie)).not.toBe(first);
    expect(await sessionStore.read(first)).toBeNull();
    expect(
      (await callback(request("/api/auth/callback?code=code"))).headers.get(
        "location",
      ),
    ).toBe(origin + "/unauthorized");
    const { id, session } = await readSession();
    const result = await logout(
      request("/api/auth/logout", {
        method: "POST",
        headers: { origin, "X-CSRF-Token": session.csrf },
      }),
    );
    expect(result.status).toBe(200);
    expect(mocks.revoke).toHaveBeenCalledOnce();
    expect(await sessionStore.read(id)).toBeNull();
  });

  it("rejects invalid and replayed state, nonce, and API audience", async () => {
    const start = await signIn();
    const binding = mocks.cookies.get(transactionCookie)!;
    expect(
      (
        await callback(request("/api/auth/callback?code=code&state=forged"))
      ).headers.get("location"),
    ).toBe(origin + "/unauthorized");
    mocks.cookies.set(transactionCookie, binding);
    const state = new URL(start.headers.get("location")!).searchParams.get(
      "state",
    );
    expect(
      (
        await callback(request("/api/auth/callback?code=code&state=" + state))
      ).headers.get("location"),
    ).toBe(origin + "/unauthorized");
    returnedNonce = "invalid";
    expect((await login()).headers.get("location")).toBe(
      origin + "/unauthorized",
    );
    returnedNonce = undefined;
    returnedAudience = "wrong-audience";
    expect((await login()).headers.get("location")).toBe(
      origin + "/unauthorized",
    );
    returnedAudience = audience;
    idIssuer = "https://untrusted.example.test";
    expect((await login()).headers.get("location")).toBe(
      origin + "/unauthorized",
    );
    expect(mocks.cookies.has(sessionCookie)).toBe(false);
  });

  it("serializes concurrent refresh and rejects an expired server-side session", async () => {
    await login();
    const { id, raw, session } = await readSession();
    expect(
      await sessionStore.replace(
        id,
        raw,
        JSON.stringify({ ...session, expiresAt: Date.now() }),
        30000,
      ),
    ).toBe(true);
    mocks.refresh.mockImplementation(async () => {
      await new Promise((resolve) => setTimeout(resolve, 150));
      return tokenSet();
    });
    const responses = await Promise.all([
      operation("Memberships"),
      operation("Memberships"),
    ]);
    expect(responses.map((response) => response.status)).toEqual([200, 200]);
    expect(mocks.refresh).toHaveBeenCalledOnce();
    const current = await readSession();
    await sessionStore.replace(
      id,
      current.raw,
      JSON.stringify({ ...current.session, idle: Date.now() - 1 }),
      30000,
    );
    expect(await responseCode(await operation("Memberships"))).toBe(
      "UNAUTHENTICATED",
    );
  });

  it("fails closed when the identity provider cannot exchange the code", async () => {
    mocks.exchange.mockRejectedValueOnce(
      new TypeError("simulated network failure"),
    );
    expect((await login()).status).toBe(503);
    expect(mocks.cookies.has(sessionCookie)).toBe(false);
  });

  it("prevents an in-flight refresh from recreating a logged-out session", async () => {
    await login();
    const { id, raw, session } = await readSession();
    await sessionStore.replace(
      id,
      raw,
      JSON.stringify({ ...session, expiresAt: Date.now() }),
      30000,
    );
    const started = Promise.withResolvers<void>();
    const release = Promise.withResolvers<void>();
    mocks.refresh.mockImplementation(async () => {
      started.resolve();
      await release.promise;
      return tokenSet();
    });
    const pending = operation("Memberships");
    await started.promise;
    const response = await logout(
      request("/api/auth/logout", {
        method: "POST",
        headers: { origin, "X-CSRF-Token": session.csrf },
      }),
    );
    release.resolve();
    expect(response.status).toBe(200);
    expect(await responseCode(await pending)).toBe("UNAUTHENTICATED");
    expect(await sessionStore.read(id)).toBeNull();
  });

  it("fails closed for missing Redis session and rejects unapproved, anonymous, and cross-origin requests", async () => {
    expect(await responseCode(await operation("Memberships"))).toBe(
      "UNAUTHENTICATED",
    );
    await login();
    expect(await responseCode(await operation("Introspect"))).toBe("BAD_INPUT");
    expect(
      await responseCode(
        await operation("Memberships", {}, undefined, {
          origin: "https://other.example.test",
        }),
      ),
    ).toBe("FORBIDDEN");
    await sessionStore.remove((await readSession()).id);
    expect(await responseCode(await operation("Memberships"))).toBe(
      "UNAUTHENTICATED",
    );
  });

  it("uses Redis tenant context, rejects missing CSRF and a forged tenant, and reports revocation", async () => {
    const csrf = await selected();
    expect(
      await responseCode(
        await operation("SelectTenant", {
          tenantId: tenantB,
          expectedRevision: 1,
        }),
      ),
    ).toBe("FORBIDDEN");
    allowed = [tenantA];
    expect(
      await responseCode(
        await operation(
          "SelectTenant",
          { tenantId: tenantB, expectedRevision: 1 },
          csrf,
        ),
      ),
    ).toBe("FORBIDDEN");
    const result = await operation(
      "PeopleDirectory",
      { expectedRevision: 1 },
      undefined,
      { "X-Tenant-ID": tenantB },
    );
    expect(await result.json()).toMatchObject({
      data: { people: { items: [{ id: tenantA }] } },
    });
    allowed = [];
    expect(
      await responseCode(
        await operation("PeopleDirectory", { expectedRevision: 1 }),
      ),
    ).toBe("FORBIDDEN");
    const discovered = await operation("Memberships");
    expect(await discovered.json()).toMatchObject({
      data: { memberships: { tenants: [], selection: null } },
    });
  });

  it("discards a pending directory response after the tenant changes", async () => {
    const csrf = await selected();
    const started = Promise.withResolvers<void>();
    const release = Promise.withResolvers<void>();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: URL | RequestInfo, init?: RequestInit) => {
        const url = new URL(String(input));
        if (url.pathname.endsWith("/tenants/people")) {
          started.resolve();
          await release.promise;
        }
        return backend(input, init);
      }),
    );
    const old = operation("PeopleDirectory", { expectedRevision: 1 });
    await started.promise;
    const switched = await operation(
      "SelectTenant",
      { tenantId: tenantB, expectedRevision: 1 },
      csrf,
    );
    expect(await switched.json()).toMatchObject({
      data: { selectTenant: { revision: 2 } },
    });
    release.resolve();
    expect(await responseCode(await old)).toBe("CONFLICT");
  });

  it("rejects concurrent tenant selections and maps backend authentication errors", async () => {
    const csrf = await selected();
    const started = Promise.withResolvers<void>();
    const release = Promise.withResolvers<void>();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: URL | RequestInfo, init?: RequestInit) => {
        if (new URL(String(input)).pathname.endsWith("/session/tenant")) {
          started.resolve();
          await release.promise;
        }
        return backend(input, init);
      }),
    );
    const first = operation(
      "SelectTenant",
      { tenantId: tenantB, expectedRevision: 1 },
      csrf,
    );
    await started.promise;
    expect(
      await responseCode(
        await operation(
          "SelectTenant",
          { tenantId: tenantA, expectedRevision: 1 },
          csrf,
        ),
      ),
    ).toBe("CONFLICT");
    release.resolve();
    expect(await (await first).json()).toMatchObject({
      data: { selectTenant: { revision: 2 } },
    });
    directoryStatus = 401;
    expect(
      await responseCode(
        await operation("PeopleDirectory", { expectedRevision: 2 }),
      ),
    ).toBe("UNAUTHENTICATED");
  });

  it("rejects a malformed persisted session instead of trusting it", async () => {
    await login();
    const { id, raw } = await readSession();
    expect(await sessionStore.replace(id, raw, "{}", 30000)).toBe(true);
    expect(await responseCode(await operation("Memberships"))).toBe(
      "UNAUTHENTICATED",
    );
  });

  it("fails closed during a Redis outage and recovers only with a valid session", async () => {
    await login();
    const container = process.env.PEOPLE_TEST_REDIS_CONTAINER!;
    execFileSync("docker", ["pause", container]);
    try {
      expect(await responseCode(await operation("Memberships"))).toBe(
        "UNAVAILABLE",
      );
    } finally {
      execFileSync("docker", ["unpause", container]);
    }
    expect((await operation("Memberships")).status).toBe(200);
  });

  it("uses a bounded lookahead and preserves the upstream correlation ID", async () => {
    await selected();
    const fetch = vi.fn(backend);
    vi.stubGlobal("fetch", fetch);
    const response = await operation("PeopleDirectory", {
      expectedRevision: 1,
      size: 1,
    });
    expect(response.headers.get("x-upstream-request-id")).toBe(
      "backend-test-id",
    );
    expect(await response.json()).toMatchObject({
      data: { people: { page: 0, hasNext: true } },
    });
    expect(
      fetch.mock.calls.map(([url]) => new URL(String(url)).search),
    ).toEqual(["?page=0&size=1", "?page=1&size=1"]);
  });

  it("does not expose tokens or session IDs in JSON and enforces pagination bounds", async () => {
    await selected();
    const response = await operation("Memberships");
    expect(response.headers.get("cache-control")).toContain("no-store");
    const content = await response.text();
    const { id, session } = await readSession();
    for (const secret of [
      id,
      session.accessToken,
      session.refreshToken,
      process.env.PEOPLE_OIDC_CLIENT_SECRET!,
    ]) {
      expect(content).not.toContain(secret);
    }
    expect(
      await responseCode(
        await operation("PeopleDirectory", { expectedRevision: 1, size: 101 }),
      ),
    ).toBe("BAD_INPUT");
  });
});
