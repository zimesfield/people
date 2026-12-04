import "server-only";
import * as oidc from "openid-client";
import { cookies } from "next/headers";
import { NextResponse } from "next/server";
import { config, requireConfig, IntegrationError } from "./config";
import { oidcClient, unavailableIssuer, verifiedTokens } from "./oidc";
import {
  checkCsrf,
  checkOrigin,
  cookieOptions,
  createSession,
  readSession,
  sessionCookie,
  transactionCookie,
} from "./session";
import { opaque, randomValue, sessionStore } from "./session-store";

function redirect(path: string, origin: string) {
  return new NextResponse(null, {
    status: 303,
    headers: {
      Location: new URL(path, origin).href,
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
    },
  });
}

function unavailable() {
  return new NextResponse("Integration unavailable", {
    status: 503,
    headers: { "Cache-Control": "no-store" },
  });
}

export async function signIn() {
  const settings = config();
  if (!settings) return unavailable();
  try {
    const client = await oidcClient();
    const jar = await cookies();
    const id = randomValue();
    const transaction = {
      state: oidc.randomState(),
      nonce: oidc.randomNonce(),
      verifier: oidc.randomPKCECodeVerifier(),
    };
    if (
      !(await sessionStore.replace(
        id,
        null,
        JSON.stringify(transaction),
        300000,
      ))
    )
      return unavailable();
    jar.set(transactionCookie, id, { ...cookieOptions, maxAge: 300 });
    const url = oidc.buildAuthorizationUrl(client, {
      redirect_uri: settings.PEOPLE_WEB_ORIGIN + "/api/auth/callback",
      scope: "openid",
      state: transaction.state,
      nonce: transaction.nonce,
      code_challenge: await oidc.calculatePKCECodeChallenge(
        transaction.verifier,
      ),
      code_challenge_method: "S256",
    });
    return redirect(url.href, settings.PEOPLE_WEB_ORIGIN);
  } catch {
    return unavailable();
  }
}

export async function callback(request: Request) {
  const settings = config();
  if (!settings) return unavailable();
  try {
    const jar = await cookies();
    const id = jar.get(transactionCookie)?.value;
    jar.set(transactionCookie, "", { ...cookieOptions, maxAge: 0 });
    const raw = opaque(id) ? await sessionStore.consume(id) : null;
    if (!raw) return redirect("/unauthorized", settings.PEOPLE_WEB_ORIGIN);
    const transaction = JSON.parse(raw);
    const incoming = new URL(request.url);
    const callbackUrl = new URL(
      "/api/auth/callback" + incoming.search,
      settings.PEOPLE_WEB_ORIGIN,
    );
    const client = await oidcClient();
    const tokens = await oidc.authorizationCodeGrant(client, callbackUrl, {
      expectedState: transaction.state,
      expectedNonce: transaction.nonce,
      pkceCodeVerifier: transaction.verifier,
      idTokenExpected: true,
    });
    const subject = tokens.claims()?.sub;
    if (!subject) return redirect("/unauthorized", settings.PEOPLE_WEB_ORIGIN);
    await createSession(subject, await verifiedTokens(tokens, subject));
    return redirect("/", settings.PEOPLE_WEB_ORIGIN);
  } catch (error) {
    if (
      unavailableIssuer(error) ||
      (error instanceof IntegrationError && error.code === "UNAVAILABLE")
    )
      return unavailable();
    return redirect("/unauthorized", settings.PEOPLE_WEB_ORIGIN);
  }
}

export async function logout(request: Request) {
  try {
    const settings = requireConfig();
    checkOrigin(request);
    const current = await readSession();
    checkCsrf(request.headers.get("x-csrf-token"), current.session);
    await sessionStore.remove(current.id);
    (await cookies()).set(sessionCookie, "", { ...cookieOptions, maxAge: 0 });
    let providerLogout: string | undefined;
    try {
      const client = await oidcClient();
      await oidc.tokenRevocation(client, current.session.refreshToken, {
        token_type_hint: "refresh_token",
      });
      providerLogout = oidc.buildEndSessionUrl(client, {
        client_id: settings.PEOPLE_OIDC_CLIENT_ID,
        post_logout_redirect_uri: settings.PEOPLE_WEB_ORIGIN + "/login",
      }).href;
    } catch {
      /* The Redis session has already been invalidated. */
    }
    return NextResponse.json(
      { providerLogout },
      { headers: { "Cache-Control": "no-store" } },
    );
  } catch (error) {
    const code = error instanceof IntegrationError ? error.code : "UNAVAILABLE";
    return NextResponse.json(
      { code },
      {
        status:
          code === "FORBIDDEN"
            ? 403
            : code === "UNAUTHENTICATED"
              ? 401
              : code === "CONFLICT"
                ? 409
                : 503,
        headers: { "Cache-Control": "no-store" },
      },
    );
  }
}
