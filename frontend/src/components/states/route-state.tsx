import type { ReactNode } from "react";

export function RouteState({
  title,
  children,
  role,
}: {
  title: string;
  children?: ReactNode;
  role?: "status" | "alert";
}) {
  return (
    <section className="surface space-y-3 p-6" role={role}>
      <h1 className="text-2xl font-semibold">{title}</h1>
      {children}
    </section>
  );
}
