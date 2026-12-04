"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import {
  Building2,
  Menu,
  Moon,
  Users,
  BriefcaseBusiness,
  LayoutDashboard,
  X,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { RouteState } from "@/components/states/route-state";
import type {
  DirectorySource,
  TenantSummary,
} from "@/features/tenancy/contracts";
import { DirectoryView } from "@/features/tenancy/directory-view";
import { Overview } from "@/features/dashboard/overview";

const items = [
  { key: "dashboard", path: "", icon: LayoutDashboard },
  { key: "people", path: "/people", icon: Users },
  { key: "employment", path: "/employment", icon: BriefcaseBusiness },
] as const;

export function Workspace({
  tenants,
  source,
  prefix,
}: {
  tenants: readonly TenantSummary[];
  source: DirectorySource;
  prefix: string;
}) {
  const t = useTranslations("Shell");
  const [tenantId, setTenantId] = useState(tenants[0]?.id ?? "");
  const [dark, setDark] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const opener = useRef<HTMLButtonElement>(null);
  const path = usePathname().slice(prefix.length);
  const tenant = tenants.find((item) => item.id === tenantId);
  const current = items.find((item) => item.path === path);
  const title = current ? t(current.key) : t("tenant");

  useEffect(() => {
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    return () => {
      delete document.documentElement.dataset.theme;
    };
  }, [dark]);

  const navigation = (
    <nav aria-label="Workspace" className="grid gap-2">
      {items
        .filter(
          (item) =>
            item.key === "dashboard" || tenant?.directories.includes(item.key),
        )
        .map((item) => (
          <Link
            key={item.key}
            href={prefix + item.path}
            prefetch={false}
            aria-current={path === item.path ? "page" : undefined}
            className={`flex min-h-11 items-center gap-3 rounded-lg px-3 ${path === item.path ? "bg-[var(--canvas)] font-semibold brand" : "muted"}`}
          >
            <item.icon aria-hidden="true" size={18} />
            {t(item.key)}
          </Link>
        ))}
    </nav>
  );

  const tenantPicker = (
    <select
      aria-label={t("tenant")}
      className="control max-w-full min-w-0 truncate"
      value={tenantId}
      onChange={(event) => setTenantId(event.target.value)}
    >
      {tenants.map((item) => (
        <option key={item.id} value={item.id}>
          {item.name}
        </option>
      ))}
    </select>
  );

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[248px_minmax(0,1fr)]">
      <a className="skip control" href="#main">
        {t("skip")}
      </a>
      <aside className="hidden border-r border-[var(--border)] bg-[var(--surface)] p-5 lg:block">
        <div className="mb-8 flex items-center gap-3 font-semibold">
          <Building2 aria-hidden="true" className="brand" />
          Zimesfield People
        </div>
        {navigation}
      </aside>
      <dialog
        ref={dialog}
        aria-label="Workspace navigation"
        onClose={() => opener.current?.focus()}
        onClick={(event) => {
          if (event.target instanceof Element && event.target.closest("a"))
            dialog.current?.close();
        }}
        className="m-0 h-full max-h-none w-72 max-w-[90vw] bg-[var(--surface)] p-5 text-[var(--text)] backdrop:bg-black/50"
      >
        <div className="mb-5 flex items-center justify-between">
          <strong>Zimesfield People</strong>
          <Button
            aria-label="Close navigation"
            onClick={() => dialog.current?.close()}
          >
            <X aria-hidden="true" size={18} />
          </Button>
        </div>
        {navigation}
      </dialog>
      <div className="min-w-0">
        <header className="flex min-h-16 flex-wrap items-center gap-2 border-b border-[var(--border)] bg-[var(--surface)] px-4 md:px-8">
          <div className="lg:hidden">
            <Button
              ref={opener}
              aria-label={t("menu")}
              onClick={() => dialog.current?.showModal()}
            >
              <Menu aria-hidden="true" size={18} />
            </Button>
          </div>
          <nav aria-label="Breadcrumb" className="muted hidden sm:block">
            <Link href={prefix}>{t("dashboard")}</Link>
            {title !== t("dashboard") && (
              <span>
                {" "}
                / <span aria-current="page">{title}</span>
              </span>
            )}
          </nav>
          <div className="ml-auto flex min-w-0 items-center gap-2">
            {tenantPicker}
            <Button
              aria-label={t("theme")}
              aria-pressed={dark}
              onClick={() => setDark(!dark)}
            >
              <Moon aria-hidden="true" size={18} />
            </Button>
            <details className="relative">
              <summary className="control cursor-pointer">
                {t("account")}
              </summary>
              <div className="surface absolute right-0 z-10 mt-2 w-48 p-4">
                <strong>Preview reviewer</strong>
                <p className="muted">Fictional account</p>
              </div>
            </details>
          </div>
        </header>
        <main
          id="main"
          tabIndex={-1}
          className="mx-auto max-w-[1440px] space-y-5 p-4 md:p-8"
        >
          <p className="brand text-sm font-medium">
            Development preview · Fictional data
          </p>
          <h1 className="text-3xl font-semibold tracking-tight">{title}</h1>
          <p className="sr-only" aria-live="polite">
            {tenant?.name}
          </p>
          {!tenant ? (
            <RouteState title="No preview tenants" />
          ) : path === "/select-tenant" ? (
            tenantPicker
          ) : !current || current.key === "dashboard" ? (
            <Overview tenant={tenant} prefix={prefix} />
          ) : tenant.directories.includes(current.key) ? (
            <DirectoryView
              key={tenant.id + path}
              source={source}
              tenantId={tenant.id}
              directory={current.key}
              title={title}
            />
          ) : (
            <RouteState title="Directory unavailable">
              <p className="muted">
                Switch to a preview tenant with access to this directory.
              </p>
            </RouteState>
          )}
        </main>
      </div>
    </div>
  );
}
