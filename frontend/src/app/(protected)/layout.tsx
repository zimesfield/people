import type { ReactNode } from "react";
export const dynamic = "force-dynamic";
export default function Layout({ children }: { children: ReactNode }) {
  return <main className="mx-auto max-w-5xl p-6">{children}</main>;
}
