"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { RouteState } from "@/components/states/route-state";
import { DirectoryTable } from "@/components/tables/directory-table";
import type { DirectoryRow } from "./contracts";

export type View = "dashboard" | "people" | "employment" | "select-tenant";

type Tenant = { id: string; name: string; permissions: string[] };
type Memberships = {
  tenants: Tenant[];
  selection: { tenant: Tenant; revision: number } | null;
  revision: number;
  csrf: string;
};
type Page<T> = { page: number; items: T[]; hasNext: boolean; revision: number };
type Person = {
  id: string;
  firstName: string;
  lastName: string;
  workEmail: string | null;
  status: string;
};
type Employment = {
  id: string;
  personId: string;
  organisationId: string;
  startDate: string;
  endDate: string | null;
  status: string;
};

async function query<T>(
  id: string,
  variables: object,
  signal: AbortSignal,
  csrf?: string,
) {
  const response = await fetch("/api/graphql", {
    method: "POST",
    signal,
    cache: "no-store",
    headers: {
      "Content-Type": "application/json",
      ...(csrf ? { "X-CSRF-Token": csrf } : {}),
    },
    body: JSON.stringify({ id, variables }),
  });
  const result = await response.json();
  if (!response.ok || result.errors || !result.data) {
    throw new Error(result.errors?.[0]?.extensions?.code ?? "UNAVAILABLE");
  }
  return result.data as T;
}

function errorCode(error: unknown) {
  return error instanceof Error ? error.message : "UNAVAILABLE";
}

function Directory({
  view,
  revision,
  epoch,
  reload,
}: {
  view: "people" | "employment";
  revision: number;
  epoch: React.RefObject<number>;
  reload: () => void;
}) {
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<
    (Page<DirectoryRow> & { requestedPage: number }) | null
  >(null);
  const [error, setError] = useState<{ code: string; page: number } | null>(
    null,
  );
  const title = view === "people" ? "People" : "Employment";
  useEffect(() => {
    const controller = new AbortController();
    const generation = epoch.current;
    const variables = { page, expectedRevision: revision };
    async function load() {
      try {
        const response =
          view === "people"
            ? await query<{ people: Page<Person> }>(
                "PeopleDirectory",
                variables,
                controller.signal,
              ).then(({ people }) => ({
                ...people,
                items: people.items.map(
                  ({ id, firstName, lastName, workEmail, status }) => ({
                    id,
                    name: firstName + " " + lastName,
                    context: workEmail ?? "—",
                    status,
                  }),
                ),
              }))
            : await query<{ employment: Page<Employment> }>(
                "EmploymentDirectory",
                variables,
                controller.signal,
              ).then(({ employment }) => ({
                ...employment,
                items: employment.items.map(
                  ({
                    id,
                    personId,
                    organisationId,
                    startDate,
                    endDate,
                    status,
                  }) => ({
                    id,
                    name: personId,
                    context: organisationId,
                    date: startDate,
                    endDate: endDate ?? undefined,
                    status,
                  }),
                ),
              }));
        if (
          !controller.signal.aborted &&
          epoch.current === generation &&
          response.revision === revision
        ) {
          setError(null);
          setResult({ ...response, requestedPage: page });
        }
      } catch (error) {
        if (!controller.signal.aborted && epoch.current === generation) {
          const code = errorCode(error);
          if (code === "CONFLICT") reload();
          else setError({ code, page });
        }
      }
    }
    void load();
    return () => controller.abort();
  }, [page, revision, view, epoch, reload]);

  if (error?.page === page) return <Failure code={error.code} />;
  if (result?.requestedPage !== page)
    return <p role="status">Loading {title.toLowerCase()}…</p>;
  return (
    <>
      {result.items.length === 0 && <p role="status">No records to display</p>}
      <DirectoryTable
        rows={result.items}
        title={title}
        employment={view === "employment"}
        page={page}
        setPage={setPage}
        serverPage={{ hasNext: result.hasNext }}
      />
    </>
  );
}

function Failure({ code }: { code: string }) {
  if (code === "UNAUTHENTICATED")
    return (
      <RouteState title="Session expired">
        <Link href="/session-expired">Sign in again</Link>
      </RouteState>
    );
  if (code === "FORBIDDEN")
    return (
      <RouteState title="Access denied">
        <Link href="/forbidden">View access information</Link>
      </RouteState>
    );
  return (
    <RouteState title="Integration unavailable">
      <p>Connect the workspace to access tenant records.</p>
    </RouteState>
  );
}

export default function IntegratedWorkspace({ view }: { view: View }) {
  const [data, setData] = useState<Memberships | null>(null);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const epoch = useRef(0);
  const channel = useRef<BroadcastChannel | null>(null);
  const reload = useCallback(() => {
    epoch.current += 1;
    setData(null);
    setError("");
    setReloadKey((key) => key + 1);
  }, []);

  useEffect(() => {
    if (typeof BroadcastChannel === "undefined") return;
    const bus = new BroadcastChannel("people-tenant-selection");
    channel.current = bus;
    bus.onmessage = ({ data }) => {
      if (data === "switching") {
        epoch.current += 1;
        setData(null);
      }
      if (data === "reload") reload();
    };
    return () => {
      channel.current = null;
      bus.close();
    };
  }, [reload]);

  useEffect(() => {
    const controller = new AbortController();
    const generation = epoch.current;
    void query<{ memberships: Memberships }>(
      "Memberships",
      {},
      controller.signal,
    )
      .then(({ memberships }) => {
        if (!controller.signal.aborted && epoch.current === generation)
          setData(memberships);
      })
      .catch((error) => {
        if (!controller.signal.aborted && epoch.current === generation)
          setError(errorCode(error));
      });
    return () => controller.abort();
  }, [reloadKey]);

  async function select(tenantId: string) {
    if (!data || !tenantId) return;
    epoch.current += 1;
    setNotice("");
    setData(null);
    channel.current?.postMessage("switching");
    try {
      await query(
        "SelectTenant",
        { tenantId, expectedRevision: data.revision },
        AbortSignal.timeout(7000),
        data.csrf,
      );
    } catch (error) {
      setNotice(
        errorCode(error) === "FORBIDDEN"
          ? "You do not have access to that workspace."
          : "The workspace selection could not be completed.",
      );
    } finally {
      channel.current?.postMessage("reload");
      reload();
    }
  }

  async function logout() {
    if (!data) return;
    try {
      const response = await fetch("/api/auth/logout", {
        method: "POST",
        headers: { "X-CSRF-Token": data.csrf },
      });
      if (!response.ok) throw new Error();
      const { providerLogout } = await response.json();
      channel.current?.postMessage("reload");
      location.assign(providerLogout ?? "/login?signedOut=local");
    } catch {
      setNotice("Sign-out could not be confirmed. Try again.");
    }
  }

  if (error) return <Failure code={error} />;
  if (!data) return <p role="status">Loading workspace…</p>;
  const selected = data.selection?.tenant;
  const canRead = selected?.permissions.includes("employee.read.basic");
  return (
    <div className="space-y-5">
      <nav aria-label="Workspace" className="flex flex-wrap gap-3">
        <Link href="/">Dashboard</Link>
        {canRead && (
          <>
            <Link href="/people">People</Link>
            <Link href="/employment">Employment</Link>
          </>
        )}
        <Button onClick={logout}>Sign out</Button>
      </nav>
      <label className="flex flex-wrap items-center gap-2">
        Workspace
        <select
          className="control"
          value={selected?.id ?? ""}
          onChange={(event) => void select(event.target.value)}
        >
          <option value="" disabled>
            Select a workspace
          </option>
          {data.tenants.map((tenant) => (
            <option value={tenant.id} key={tenant.id}>
              {tenant.name}
            </option>
          ))}
        </select>
      </label>
      {notice && <p role="alert">{notice}</p>}
      <h1 className="text-2xl font-semibold">
        {view === "select-tenant"
          ? "Select tenant"
          : view === "people"
            ? "People"
            : view === "employment"
              ? "Employment"
              : "Dashboard"}
      </h1>
      {data.tenants.length === 0 && <p>No active workspace memberships.</p>}
      {!selected && data.tenants.length > 0 && (
        <p>Select a workspace to continue.</p>
      )}
      {selected && (view === "people" || view === "employment") && (
        <Directory
          key={view + ":" + data.revision}
          view={view}
          revision={data.revision}
          epoch={epoch}
          reload={reload}
        />
      )}
      {selected && view === "dashboard" && <p>{selected.name}</p>}
    </div>
  );
}
