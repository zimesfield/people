import "server-only";
import { randomUUID } from "node:crypto";
import { GraphQLError } from "graphql";
import { createSchema, createYoga } from "graphql-yoga";
import { z } from "zod";
import { IntegrationError } from "./config";
import { directory, memberships, selectTenant } from "./people-api";
import { activeSession, checkCsrf, checkOrigin } from "./session";

const operations = {
  Memberships:
    "query Memberships { memberships { tenants { id name permissions } selection { tenant { id name permissions } revision } revision csrf } }",
  SelectTenant:
    "mutation SelectTenant($tenantId: ID!, $expectedRevision: Int!) { selectTenant(tenantId: $tenantId, expectedRevision: $expectedRevision) { tenant { id name permissions } revision } }",
  PeopleDirectory:
    "query PeopleDirectory($page: Int!, $size: Int!, $expectedRevision: Int!) { people(page: $page, size: $size, expectedRevision: $expectedRevision) { items { id firstName lastName workEmail status } page hasNext revision } }",
  EmploymentDirectory:
    "query EmploymentDirectory($page: Int!, $size: Int!, $expectedRevision: Int!) { employment(page: $page, size: $size, expectedRevision: $expectedRevision) { items { id personId organisationId startDate endDate status } page hasNext revision } }",
} as const;

const revision = z.number().int().min(0).max(2147483647);
const page = z.strictObject({
  page: revision.default(0),
  size: z.number().int().min(1).max(100).default(20),
  expectedRevision: revision,
});
const envelope = z.strictObject({
  id: z.enum([
    "Memberships",
    "SelectTenant",
    "PeopleDirectory",
    "EmploymentDirectory",
  ]),
  variables: z.record(z.string(), z.unknown()).default({}),
});
const limit = 16384;

interface Context {
  current: Awaited<ReturnType<typeof activeSession>>;
  signal: AbortSignal;
  correlation: { upstreamId?: string; failure?: IntegrationError["code"] };
}
type Page = z.infer<typeof page>;

async function resolve<T>(context: Context, action: () => Promise<T>) {
  try {
    return await action();
  } catch (error) {
    if (error instanceof IntegrationError) {
      context.correlation.upstreamId = error.upstreamId;
      context.correlation.failure = error.code;
      throw new GraphQLError(error.code, { extensions: { code: error.code } });
    }
    context.correlation.failure = "UNAVAILABLE";
    throw new GraphQLError("UNAVAILABLE", {
      extensions: { code: "UNAVAILABLE" },
    });
  }
}

async function directoryResolver(
  context: Context,
  type: "people" | "employment",
  args: Page,
) {
  const result = await directory(context.current, type, args, context.signal);
  context.correlation.upstreamId = result.requestId;
  return result.data;
}

const yoga = createYoga<Context>({
  graphqlEndpoint: "/api/graphql",
  graphiql: false,
  landingPage: false,
  logging: false,
  maskedErrors: { isDev: false },
  cors: false,
  schema: createSchema<Context>({
    typeDefs: `
      type Query {
        memberships: Memberships!
        people(page: Int!, size: Int!, expectedRevision: Int!): PeoplePage!
        employment(page: Int!, size: Int!, expectedRevision: Int!): EmploymentPage!
      }
      type Mutation { selectTenant(tenantId: ID!, expectedRevision: Int!): TenantContext! }
      type Memberships { tenants: [Tenant!]!, selection: TenantContext, revision: Int!, csrf: String! }
      type Tenant { id: ID!, name: String!, permissions: [String!]! }
      type TenantContext { tenant: Tenant!, revision: Int! }
      type PeoplePage { page: Int!, hasNext: Boolean!, revision: Int!, items: [Person!]! }
      type EmploymentPage { page: Int!, hasNext: Boolean!, revision: Int!, items: [Employment!]! }
      type Person { id: ID!, firstName: String!, lastName: String!, workEmail: String, status: String! }
      type Employment { id: ID!, personId: ID!, organisationId: ID!, startDate: String!, endDate: String, status: String! }
    `,
    resolvers: {
      Query: {
        memberships: (_: unknown, _args: unknown, context: Context) =>
          resolve(context, () => memberships(context.current, context.signal)),
        people: (_: unknown, args: Page, context: Context) =>
          resolve(context, () => directoryResolver(context, "people", args)),
        employment: (_: unknown, args: Page, context: Context) =>
          resolve(context, () =>
            directoryResolver(context, "employment", args),
          ),
      },
      Mutation: {
        selectTenant: (
          _: unknown,
          args: { tenantId: string; expectedRevision: number },
          context: Context,
        ) =>
          resolve(context, () =>
            selectTenant(
              context.current,
              args.tenantId,
              args.expectedRevision,
              context.signal,
            ),
          ),
      },
    },
  }),
});

async function body(request: Request, signal: AbortSignal) {
  if (!request.body || Number(request.headers.get("content-length")) > limit)
    throw new IntegrationError("BAD_INPUT");
  const reader = request.body.getReader();
  const cancel = () => {
    void reader.cancel().catch(() => {});
  };
  signal.addEventListener("abort", cancel, { once: true });
  try {
    const decoder = new TextDecoder("utf-8", { fatal: true });
    let text = "";
    let length = 0;
    while (true) {
      signal.throwIfAborted();
      const { done, value } = await reader.read();
      signal.throwIfAborted();
      if (done) return JSON.parse(text + decoder.decode()) as unknown;
      length += value.byteLength;
      if (length > limit) throw new IntegrationError("BAD_INPUT");
      text += decoder.decode(value, { stream: true });
    }
  } finally {
    signal.removeEventListener("abort", cancel);
    cancel();
  }
}

export async function graphql(request: Request) {
  const headers = new Headers({
    "Cache-Control": "private, no-store",
    "X-Request-ID": randomUUID(),
  });
  const signal = AbortSignal.any([request.signal, AbortSignal.timeout(5000)]);
  try {
    checkOrigin(request);
    if (
      request.headers.get("content-type")?.split(";")[0].trim() !==
      "application/json"
    )
      throw new IntegrationError("BAD_INPUT");
    const current = await activeSession(signal);
    const operation = envelope.parse(await body(request, signal));
    const { id } = operation;
    const variables =
      id === "Memberships"
        ? z.strictObject({}).parse(operation.variables)
        : id === "SelectTenant"
          ? z
              .strictObject({
                tenantId: z.string().length(26),
                expectedRevision: revision,
              })
              .parse(operation.variables)
          : page.parse(operation.variables);
    if (id === "SelectTenant")
      checkCsrf(request.headers.get("x-csrf-token"), current.session);
    const context: Context = { current, signal, correlation: {} };
    const internal = new Request(new URL("/api/graphql", request.url), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      signal,
      body: JSON.stringify({
        query: operations[id],
        operationName: id,
        variables,
      }),
    });
    const response = await yoga.handleRequest(internal, context);
    if (context.correlation.upstreamId)
      headers.set("X-Upstream-Request-ID", context.correlation.upstreamId);
    if (context.correlation.failure) {
      const code = context.correlation.failure;
      return Response.json(
        { errors: [{ message: code, extensions: { code } }] },
        { headers },
      );
    }
    for (const [name, value] of headers) response.headers.set(name, value);
    return response;
  } catch (error) {
    const code = signal.aborted
      ? "UNAVAILABLE"
      : error instanceof IntegrationError
        ? error.code
        : error instanceof z.ZodError || error instanceof SyntaxError
          ? "BAD_INPUT"
          : "UNAVAILABLE";
    const statuses = {
      BAD_INPUT: 400,
      UNAUTHENTICATED: 401,
      FORBIDDEN: 403,
      CONFLICT: 409,
      UNAVAILABLE: 503,
    };
    return Response.json(
      { errors: [{ message: code, extensions: { code } }] },
      { status: statuses[code], headers },
    );
  }
}
