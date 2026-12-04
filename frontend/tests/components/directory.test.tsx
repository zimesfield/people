import { fireEvent, render, screen } from "@testing-library/react";
import { expect, it } from "vitest";
import { RequiredFieldDemo } from "@/components/forms/required-field";
import { DirectoryView } from "@/features/tenancy/directory-view";
import type { DirectorySource } from "@/features/tenancy/contracts";

it("associates a required field error and restores focus", () => {
  render(<RequiredFieldDemo />);
  fireEvent.click(screen.getByRole("button", { name: "Check example" }));
  const input = screen.getByLabelText("Example label");
  expect(input.getAttribute("aria-describedby")).toBe(
    screen.getByRole("alert").id,
  );
  expect(document.activeElement).toBe(input);
  fireEvent.change(input, { target: { value: "Example" } });
  fireEvent.click(screen.getByRole("button", { name: "Check example" }));
  expect(screen.getByRole("status").textContent).toContain("valid");
});

it("shows loading, a request failure, then an empty state after retry", async () => {
  let calls = 0;
  const source: DirectorySource = {
    async list() {
      if (++calls === 1) throw new Error("Simulated failure");
      return [];
    },
  };
  render(
    <DirectoryView
      tenantId="fictional"
      directory="people"
      title="People"
      source={source}
    />,
  );
  expect(screen.getByRole("status").textContent).toContain("Loading");
  await screen.findByRole("alert");
  fireEvent.click(screen.getByRole("button", { name: "Retry" }));
  await screen.findByRole("heading", { name: "No records to display" });
});

it("ignores the old tenant response even when the source does not cancel it", async () => {
  let resolveOld: (
    rows: Awaited<ReturnType<DirectorySource["list"]>>,
  ) => void = () => {};
  const source: DirectorySource = {
    list(tenantId) {
      return tenantId === "old"
        ? new Promise((resolve) => {
            resolveOld = resolve;
          })
        : Promise.resolve([]);
    },
  };
  const view = render(
    <DirectoryView
      key="old"
      tenantId="old"
      directory="people"
      title="People"
      source={source}
    />,
  );
  view.rerender(
    <DirectoryView
      key="new"
      tenantId="new"
      directory="people"
      title="People"
      source={source}
    />,
  );
  resolveOld([
    { id: "old-row", name: "Old tenant record", context: "", status: "Active" },
  ]);
  await screen.findByRole("heading", { name: "No records to display" });
  expect(screen.queryByText("Old tenant record")).toBeNull();
});
