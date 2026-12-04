import Link from "next/link";
import { getTranslations } from "next-intl/server";
import { RouteState } from "@/components/states/route-state";
export default async function NotFound() {
  const t = await getTranslations("States");
  return (
    <main className="mx-auto max-w-xl p-6">
      <RouteState title={t("notFound")}>
        <Link className="control" href="/">
          {t("back")}
        </Link>
      </RouteState>
    </main>
  );
}
