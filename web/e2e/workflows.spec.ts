import { expect, test } from "@playwright/test";
import { istDate, login } from "./helpers";

test("customer books a service and pays online (sandbox)", async ({ page }) => {
  await login(page, "customer2");
  await page.goto("/services");
  await page.locator('a[href^="/services/"]', { hasText: /chair/i }).first().click();
  await expect(page.locator(".avail-GREY").first()).toBeVisible(); // calendar data loaded
  // Pick a day ~3 weeks ahead (navigate to the next month if needed).
  const day = istDate(20);
  let cell = page.locator(`[data-date="${day}"]`);
  if ((await cell.count()) === 0) {
    await page.getByRole("button", { name: /next/i }).click();
    cell = page.locator(`[data-date="${day}"]`);
  }
  await cell.first().click();
  await page.getByLabel(/Quantity/).fill("60"); // service minimum is 50 chairs
  await page.getByLabel("Location").fill("Demo village hall (e2e)");
  await page.getByRole("button", { name: "Check price & availability" }).click();
  await expect(page.getByText("Total", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: /Confirm booking|Request quote/ }).click();
  await expect(page.getByText("Booking created")).toBeVisible();
  const pay = page.getByRole("button", { name: /Pay .* online/ });
  await expect(pay).toBeVisible();
  await pay.click();
  await expect(page.getByText("Paid", { exact: true }).first()).toBeVisible();
});

test("accountant sees a balanced trial balance and balance sheet", async ({ page }) => {
  await login(page, "accountant");
  await page.goto("/app/finance/statements");
  await page.getByRole("tab", { name: "Trial balance" }).click();
  await expect(page.getByRole("tabpanel").getByText("Balanced", { exact: true }).first()).toBeVisible();
  await expect(page.getByRole("tabpanel").getByText("Mismatch", { exact: true })).toHaveCount(0);
  await page.getByRole("tab", { name: "Balance sheet" }).click();
  await expect(page.getByRole("tabpanel").getByText("Balanced", { exact: true }).first()).toBeVisible();
});

test("shareholder sees approvals with weighted vote progress", async ({ page }) => {
  await login(page, "f2");
  await page.goto("/app/approvals");
  await page.getByRole("link", { name: /Mobile Flour Mill/ }).first().click();
  await expect(page.getByText(/Needed 80/)).toBeVisible();
  await expect(page.getByText("Your vote", { exact: true })).toBeVisible();
});

test("blockchain page is honest when the network is disabled", async ({ page }) => {
  await login(page, "superadmin");
  await page.goto("/app/blockchain");
  await expect(page.getByText(/Blockchain network is disabled/i)).toBeVisible();
  await page.getByRole("button", { name: "Verify local chain" }).click();
  await expect(page.getByText(/Intact —/)).toBeVisible();
});

test("worker cannot approve salaries (no salary menu) and sees own pay", async ({ page }) => {
  await login(page, "worker2");
  await page.goto("/app/my/pay");
  await expect(page.getByRole("heading", { name: "Earnings & salary" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Approve" })).toHaveCount(0);
});

test("reports render and export", async ({ page }) => {
  await login(page, "admin");
  await page.goto("/app/reports");
  await page.getByLabel("Report").selectOption("bookings");
  await expect(page.getByText(/^Bookings \(/)).toBeVisible();
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "CSV" }).click();
  expect((await download).suggestedFilename()).toMatch(/\.csv$/);
});
