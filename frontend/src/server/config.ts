import "server-only";
import { z } from "zod";

const https = z.url({ protocol: /^https$/ }).refine((value) => {
  const url = new URL(value);
  return !url.username && !url.password && !url.search && !url.hash;
});
const seconds = (fallback: number, max: number) =>
  z.coerce.number().int().min(1).max(max).default(fallback);

const settings = z.object({
  PEOPLE_WEB_ORIGIN: https.transform((value) => new URL(value).origin),
  PEOPLE_OIDC_ISSUER_URL: https,
  PEOPLE_OIDC_JWKS_URL: https,
  PEOPLE_OIDC_CLIENT_ID: z.string().min(1),
  PEOPLE_OIDC_CLIENT_SECRET: z.string().min(1),
  PEOPLE_OIDC_ALLOWED_ALGORITHMS: z
    .string()
    .transform((value) => value.split(",").map((algorithm) => algorithm.trim()))
    .pipe(
      z
        .array(
          z.enum([
            "RS256",
            "RS384",
            "RS512",
            "PS256",
            "PS384",
            "PS512",
            "ES256",
            "ES384",
            "ES512",
          ]),
        )
        .min(1),
    ),
  PEOPLE_API_BASE_URL: https,
  PEOPLE_API_AUDIENCE: z.string().min(1),
  PEOPLE_REDIS_URL: z.url({ protocol: /^rediss$/ }),
  PEOPLE_REDIS_KEY_PREFIX: z.string().regex(/^[a-zA-Z0-9:_-]+$/),
  PEOPLE_REDIS_CONNECT_TIMEOUT_MS: z.coerce
    .number()
    .int()
    .min(100)
    .max(2500)
    .default(1000),
  PEOPLE_SESSION_IDLE_SECONDS: seconds(1800, 28800),
  PEOPLE_SESSION_MAX_SECONDS: seconds(28800, 86400),
  PEOPLE_TOKEN_REFRESH_LEEWAY_SECONDS: seconds(60, 300),
});

export class IntegrationError extends Error {
  constructor(
    public readonly code:
      | "UNAVAILABLE"
      | "UNAUTHENTICATED"
      | "FORBIDDEN"
      | "CONFLICT"
      | "BAD_INPUT",
    public readonly upstreamId?: string,
  ) {
    super(code);
  }
}

export function config() {
  if (process.env.PEOPLE_WEB_INTEGRATION_ENABLED !== "true") return null;
  const result = settings.safeParse(process.env);
  return result.success ? result.data : null;
}

export function requireConfig() {
  const settings = config();
  if (!settings) throw new IntegrationError("UNAVAILABLE");
  return settings;
}
