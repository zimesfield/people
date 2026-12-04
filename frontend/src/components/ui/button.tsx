import type { ComponentProps } from "react";

// shadcn-style owned primitive with native button semantics.
export function Button({
  className = "",
  type = "button",
  ...props
}: ComponentProps<"button">) {
  return <button type={type} className={`control ${className}`} {...props} />;
}
