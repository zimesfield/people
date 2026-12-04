import { getTranslations } from "next-intl/server";
import { RouteState } from "./route-state";

export default async function Unavailable() {
  const t = await getTranslations("States");
  return (
    <RouteState title={t("unavailable")}>
      <p className="muted">{t("description")}</p>
    </RouteState>
  );
}
