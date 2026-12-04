import "server-only";
import * as oidc from "openid-client";
import { createRemoteJWKSet, jwtVerify } from "jose";
import { IntegrationError, requireConfig } from "./config";

let discovery: Promise<oidc.Configuration> | undefined;

export function oidcClient() {
  const settings = requireConfig();
  discovery ??= oidc
    .discovery(
      new URL(settings.PEOPLE_OIDC_ISSUER_URL),
      settings.PEOPLE_OIDC_CLIENT_ID,
      {
        id_token_signed_response_alg:
          settings.PEOPLE_OIDC_ALLOWED_ALGORITHMS[0],
      },
      oidc.ClientSecretBasic(settings.PEOPLE_OIDC_CLIENT_SECRET),
      { timeout: 3, execute: [oidc.enableNonRepudiationChecks] },
    )
    .then((client) => {
      if (client.serverMetadata().jwks_uri !== settings.PEOPLE_OIDC_JWKS_URL) {
        throw new IntegrationError("UNAVAILABLE");
      }
      return client;
    })
    .catch(() => {
      discovery = undefined;
      throw new IntegrationError("UNAVAILABLE");
    });
  return discovery;
}

export function unavailableIssuer(error: unknown) {
  return (
    error instanceof TypeError ||
    (error instanceof oidc.ClientError &&
      [
        "OAUTH_TIMEOUT",
        "OAUTH_ABORT",
        "OAUTH_RESPONSE_IS_NOT_CONFORM",
      ].includes(error.code ?? ""))
  );
}

let jwks: ReturnType<typeof createRemoteJWKSet> | undefined;
export async function verifiedTokens(
  response: oidc.TokenEndpointResponse,
  subject: string | undefined,
) {
  const settings = requireConfig();
  if (
    !subject ||
    !response.refresh_token ||
    response.token_type.toLowerCase() !== "bearer"
  ) {
    throw new IntegrationError("UNAUTHENTICATED");
  }
  jwks ??= createRemoteJWKSet(new URL(settings.PEOPLE_OIDC_JWKS_URL), {
    timeoutDuration: 1500,
  });
  try {
    const { payload } = await jwtVerify(response.access_token, jwks, {
      issuer: settings.PEOPLE_OIDC_ISSUER_URL,
      audience: settings.PEOPLE_API_AUDIENCE,
      algorithms: settings.PEOPLE_OIDC_ALLOWED_ALGORITHMS,
      requiredClaims: ["exp", "nbf", "sub"],
      subject,
    });
    return {
      accessToken: response.access_token,
      refreshToken: response.refresh_token,
      expiresAt: payload.exp! * 1000,
    };
  } catch {
    throw new IntegrationError("UNAUTHENTICATED");
  }
}

export async function refresh(token: string, subject: string) {
  const client = await oidcClient();
  try {
    return await verifiedTokens(
      await oidc.refreshTokenGrant(client, token),
      subject,
    );
  } catch (error) {
    if (unavailableIssuer(error)) throw new IntegrationError("UNAVAILABLE");
    throw error;
  }
}
