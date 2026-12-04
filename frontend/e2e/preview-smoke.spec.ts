import { expect, test } from "@playwright/test";

test("renders the directories and switches fictional tenants", async ({
  page,
  isMobile,
}) => {
  await page.goto("http://127.0.0.1:3101/__dev");
  await expect(
    page.getByText("Development preview · Fictional data"),
  ).toBeVisible();
  if (isMobile) {
    await page.getByRole("button", { name: "Open navigation" }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(
      page.getByRole("button", { name: "Open navigation" }),
    ).toBeFocused();
  }
  await page.getByRole("link", { name: "Employment directory" }).click();
  await expect(page.getByRole("table", { name: "Employment" })).toBeVisible();
  await page.goto("http://127.0.0.1:3101/__dev/people");
  await expect(
    page.getByRole("rowheader", { name: "Ari Copper" }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Next", exact: true }).click();
  await expect(page.getByText("Page 2 of 2")).toBeVisible();
  await page
    .getByRole("combobox", { name: "Select tenant" })
    .selectOption("fictional-birch");
  await expect(
    page.getByRole("heading", { name: "No records to display" }),
  ).toBeVisible();
  await expect(page.getByText("Ari Copper")).toHaveCount(0);
  await page
    .getByRole("combobox", { name: "Select tenant" })
    .selectOption("fictional-copper");
  await expect(page.getByText("Page 1 of 2")).toBeVisible();
  await expect
    .poll(() =>
      page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    )
    .toBe(true);
  await page.getByRole("button", { name: "Theme" }).click();
  await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
});
