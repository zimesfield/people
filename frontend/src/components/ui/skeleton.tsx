import type { ComponentProps } from "react";
import { cn } from "@/lib/utils";

/** Owned shadcn Skeleton primitive using the workspace surface token. */
export function Skeleton({ className, ...props }: ComponentProps<"div">) {
  return (
    <div
      data-slot="skeleton"
      aria-hidden="true"
      className={cn(
        "motion-safe:animate-pulse rounded-md bg-[var(--border)]",
        className,
      )}
      {...props}
    />
  );
}
