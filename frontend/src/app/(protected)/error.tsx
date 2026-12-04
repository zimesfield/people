"use client";
import { useTranslations } from "next-intl";
import { Button } from "@/components/ui/button";
import { RouteState } from "@/components/states/route-state";
export default function ErrorPage({ reset }: { reset: () => void }) {
  const t = useTranslations("States");
  return (
    <RouteState title={t("error")} role="alert">
      <Button onClick={reset}>{t("retry")}</Button>
    </RouteState>
  );
}
