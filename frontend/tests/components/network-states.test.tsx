import { fireEvent, render, screen } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, it } from "vitest";
import { DirectoryView } from "@/features/tenancy/directory-view";
import type { DirectorySource } from "@/features/tenancy/contracts";

const url = "https://fixture.example.invalid/directory";
const server = setupServer(
  http.get(url, () => new HttpResponse(null, { status: 503 })),
);
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

it("renders a retryable network error and recovers without changing tenants", async () => {
  const source: DirectorySource = {
    async list(tenantId, directory, signal) {
      const response = await fetch(
        `${url}?tenant=${tenantId}&directory=${directory}`,
        { signal },
      );
      if (!response.ok) throw new Error("Unavailable");
      return response.json();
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
  await screen.findByRole("alert");
  server.use(
    http.get(url, () =>
      HttpResponse.json([
        {
          id: "fixture",
          name: "Recovered example",
          context: "",
          status: "Active",
        },
      ]),
    ),
  );
  fireEvent.click(screen.getByRole("button", { name: "Retry" }));
  await screen.findByRole("rowheader", { name: "Recovered example" });
});
