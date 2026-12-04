"use client";
import { Skeleton } from "@/components/ui/skeleton";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { RouteState } from "@/components/states/route-state";
import { DirectoryTable } from "@/components/tables/directory-table";
import type { Directory, DirectoryRow, DirectorySource } from "./contracts";

export function DirectoryView({
  source,
  tenantId,
  directory,
  title,
}: {
  source: DirectorySource;
  tenantId: string;
  directory: Directory;
  title: string;
}) {
  const [rows, setRows] = useState<readonly DirectoryRow[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [page, setPage] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    source.list(tenantId, directory, controller.signal).then(
      (result) => {
        if (!controller.signal.aborted) setRows(result);
      },
      () => {
        if (!controller.signal.aborted) setFailed(true);
      },
    );
    return () => controller.abort();
  }, [attempt, directory, source, tenantId]);

  if (failed)
    return (
      <RouteState title="Could not load records" role="alert">
        <Button
          onClick={() => {
            setFailed(false);
            setAttempt(attempt + 1);
          }}
        >
          Retry
        </Button>
      </RouteState>
    );
  if (rows === null)
    return (
      <RouteState title="Loading records" role="status">
        <Skeleton className="h-5 w-40" />
      </RouteState>
    );
  if (!rows.length)
    return (
      <RouteState title="No records to display">
        <p className="muted">
          This preview tenant has no records in this directory.
        </p>
      </RouteState>
    );
  return (
    <DirectoryTable
      rows={rows}
      title={title}
      employment={directory === "employment"}
      page={page}
      setPage={setPage}
    />
  );
}
