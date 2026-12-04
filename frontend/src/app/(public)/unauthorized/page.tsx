import { config } from "@/server/config";
import { getTranslations } from "next-intl/server";
import { RouteState } from "@/components/states/route-state";
export const dynamic = "force-dynamic";
export default async function Page() {
  const t = await getTranslations("Routes");
  return (
    <main className="mx-auto max-w-xl p-6">
      <RouteState title={t("unauthorized")}>
        {config() && (
          <a className="control" href="/api/auth/sign-in">
            Sign in with Keycloak
          </a>
        )}
      </RouteState>
    </main>
  );
}
