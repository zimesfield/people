import { expect, test } from "@playwright/test";

test("starts production without preview routes or fictional records", async ({
  page,
  request,
}) => {
  const origin = "http://127.0.0.1:3102";
  for (const path of ["/", "/people", "/employment", "/select-tenant"]) {
    await page.goto(origin + path);
    await expect(
      page.getByRole("heading", { name: "Integration unavailable" }),
    ).toBeVisible();
    await expect(page.getByText("Ari Copper")).toHaveCount(0);
  }
  const graph = await request.post(origin + "/api/graphql", {
    headers: { Origin: origin },
    data: { id: "Memberships" },
  });
  expect(graph.status()).toBe(503);
  expect(await graph.json()).toMatchObject({
    errors: [{ extensions: { code: "UNAVAILABLE" } }],
  });
  await page.goto(origin + "/forbidden");
  await expect(
    page.getByRole("heading", { name: "Access denied" }),
  ).toBeVisible();
  for (const path of ["/__dev", "/__dev/people", "/__dev/employment"]) {
    expect((await request.get(origin + path)).status()).toBe(404);
  }
});
