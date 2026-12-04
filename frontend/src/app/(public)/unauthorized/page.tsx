import { getTranslations } from "next-intl/server";
import { RouteState } from "@/components/states/route-state";
export default async function Page() {
  const t = await getTranslations("Routes");
  return (
    <main className="mx-auto max-w-xl p-6">
      <RouteState title={t("unauthorized")} />
    </main>
  );
}
