import { expect, type Page } from "@playwright/test";

export const PASSWORD = process.env.E2E_DEMO_PASSWORD || "Demo@1234";

/** Signs in with a fictional demo-seed account (e.g. "f1" → f1@fbn-demo.local). */
export async function login(page: Page, user: string) {
  await page.goto("/login");
  await page.getByLabel("Email").fill(`${user}@fbn-demo.local`);
  await page.getByLabel("Password").fill(PASSWORD);
  await page.getByRole("button", { name: "Sign in", exact: true }).click();
  await page.waitForURL("**/app");
}

/** A date N days from today in IST as YYYY-MM-DD. */
export function istDate(daysAhead: number) {
  const now = new Date(Date.now() + daysAhead * 86_400_000);
  return now.toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
}

export async function expectNoErrorBox(page: Page) {
  await expect(page.locator(".text-destructive", { hasText: /cannot reach|unexpected|permission/i })).toHaveCount(0);
}
