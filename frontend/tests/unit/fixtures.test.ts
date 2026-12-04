import { expect, it } from "vitest";
import { source, tenants } from "../../dev/fixtures/source";

it("keeps fictional directory records scoped to the selected tenant", async () => {
  const signal = new AbortController().signal;
  expect(
    (await source.list(tenants[0].id, "people", signal)).length,
  ).toBeGreaterThan(0);
  expect(await source.list(tenants[1].id, "people", signal)).toEqual([]);
});

it("rejects a cancelled fixture query", async () => {
  const controller = new AbortController();
  const pending = source.list(tenants[0].id, "people", controller.signal);
  controller.abort();
  await expect(pending).rejects.toMatchObject({ name: "AbortError" });
});
