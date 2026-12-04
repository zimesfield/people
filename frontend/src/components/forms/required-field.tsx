"use client";
import { useId, useRef, useState } from "react";
import { z } from "zod";
import { Button } from "@/components/ui/button";

const requiredText = z.string().trim().min(1);
export function RequiredFieldDemo() {
  const id = useId();
  const input = useRef<HTMLInputElement>(null);
  const [status, setStatus] = useState<"idle" | "invalid" | "valid">("idle");
  return (
    <form
      className="space-y-3"
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        const valid = requiredText.safeParse(input.current?.value).success;
        setStatus(valid ? "valid" : "invalid");
        if (!valid) input.current?.focus();
      }}
    >
      <label htmlFor={id}>Example label</label>
      <input
        ref={input}
        id={id}
        required
        className="control block"
        aria-invalid={status === "invalid"}
        aria-describedby={status === "invalid" ? id + "-error" : undefined}
      />
      {status === "invalid" && (
        <p id={id + "-error"} className="error" role="alert">
          Enter a value.
        </p>
      )}
      {status === "valid" && <p role="status">The example value is valid.</p>}
      <Button type="submit">Check example</Button>
    </form>
  );
}
