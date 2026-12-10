import { expect, test } from "@playwright/test";

test("landing page shows businesses from the API", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { level: 1 })).toContainText("Book local services");
  await expect(page.getByText("Green Field Tractor Services (Demo)")).toBeVisible();
});

test("service catalogue lists and filters services", async ({ page }) => {
  await page.goto("/services");
  await expect(page.getByRole("heading", { name: "Services" })).toBeVisible();
  const cards = page.locator('a[href^="/services/"]');
  await expect(cards.first()).toBeVisible();
  const total = await cards.count();
  expect(total).toBeGreaterThanOrEqual(15);
  await page.getByPlaceholder("Search services…").fill("tractor");
  await expect(cards.first()).toContainText(/tractor/i);
  expect(await cards.count()).toBeLessThan(total);
});

test("service detail shows a colour-coded availability calendar", async ({ page }) => {
  await page.goto("/services");
  await page.locator('a[href^="/services/"]', { hasText: /generator/i }).first().click();
  await expect(page.getByText("Availability")).toBeVisible();
  // Past days are GREY; at least one future day should be GREEN or YELLOW.
  await expect(page.locator(".avail-GREY").first()).toBeVisible();
  await expect(page.locator(".avail-GREEN, .avail-YELLOW").first()).toBeVisible();
  await expect(page.getByText("Fully booked")).toBeVisible(); // legend
});

test("protected pages redirect to sign in", async ({ page }) => {
  await page.goto("/app/finance/statements");
  await page.waitForURL(/\/login\?next=/);
  await expect(page.getByRole("button", { name: "Sign in", exact: true })).toBeVisible();
});

test("wrong password is rejected with a message", async ({ page }) => {
  await page.goto("/login");
  await page.getByLabel("Email").fill("customer1@fbn-demo.local");
  await page.getByLabel("Password").fill("not-the-password1");
  await page.getByRole("button", { name: "Sign in", exact: true }).click();
  await expect(page.getByText(/invalid|incorrect|credentials/i)).toBeVisible();
});
