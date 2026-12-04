import Link from "next/link";
import type { TenantSummary } from "@/features/tenancy/contracts";

export function Overview({
  tenant,
  prefix,
}: {
  tenant: TenantSummary;
  prefix: string;
}) {
  return (
    <section className="surface p-6 md:p-8">
      <h2 className="text-xl font-semibold">{tenant.name}</h2>
      <p className="muted mt-2">
        Open a directory to review this workspace’s fictional records.
      </p>
      <div className="mt-6 flex flex-wrap gap-3">
        {tenant.directories.includes("people") && (
          <Link className="control primary" href={prefix + "/people"}>
            People directory
          </Link>
        )}
        {tenant.directories.includes("employment") && (
          <Link className="control" href={prefix + "/employment"}>
            Employment directory
          </Link>
        )}
      </div>
    </section>
  );
}
