import { Button } from "@/components/ui/button";
import type { DirectoryRow } from "@/features/tenancy/contracts";

export function DirectoryTable({
  rows,
  title,
  employment,
  page,
  setPage,
  serverPage,
}: {
  rows: readonly DirectoryRow[];
  title: string;
  employment: boolean;
  page: number;
  setPage: (page: number) => void;
  serverPage?: { hasNext: boolean };
}) {
  const size = 5;
  const pages = Math.ceil(rows.length / size);
  return (
    <section className="surface">
      <div
        className="overflow-x-auto"
        tabIndex={0}
        role="region"
        aria-label={title}
      >
        <table className="w-full min-w-[520px] text-left">
          <caption className="sr-only">{title}</caption>
          <thead className="muted bg-[var(--canvas)]">
            <tr>
              <th scope="col" className="px-5 py-3">
                {employment && serverPage ? "Person ID" : "Name"}
              </th>
              <th scope="col" className="px-5 py-3">
                {employment
                  ? serverPage
                    ? "Organisation ID"
                    : "Organisation"
                  : "Work email"}
              </th>
              {employment && (
                <th scope="col" className="px-5 py-3">
                  Start date
                </th>
              )}
              {employment && serverPage && (
                <th scope="col" className="px-5 py-3">
                  End date
                </th>
              )}
              <th scope="col" className="px-5 py-3">
                Status
              </th>
            </tr>
          </thead>
          <tbody>
            {(serverPage
              ? rows
              : rows.slice(page * size, (page + 1) * size)
            ).map((row) => (
              <tr key={row.id} className="border-t border-[var(--border)]">
                <th scope="row" className="px-5 py-4 font-medium">
                  {row.name}
                </th>
                <td className="muted px-5 py-4">{row.context}</td>
                {employment && (
                  <td className="px-5 py-4">
                    {row.date &&
                      new Intl.DateTimeFormat("en", {
                        dateStyle: "medium",
                        timeZone: "Africa/Lagos",
                      }).format(new Date(row.date + "T12:00:00Z"))}
                  </td>
                )}
                {employment && serverPage && (
                  <td className="px-5 py-4">{row.endDate ?? "—"}</td>
                )}
                <td className="px-5 py-4">
                  <span className="rounded-full border border-[var(--border)] px-3 py-1 text-sm">
                    {row.status}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[var(--border)] px-5 py-3">
        <p className="muted" aria-live="polite">
          Page {page + 1}
          {!serverPage && ` of ${pages}`}
        </p>
        <div className="flex gap-2">
          <Button disabled={page === 0} onClick={() => setPage(page - 1)}>
            Previous
          </Button>
          <Button
            disabled={serverPage ? !serverPage.hasNext : page + 1 >= pages}
            onClick={() => setPage(page + 1)}
          >
            Next
          </Button>
        </div>
      </div>
    </section>
  );
}
