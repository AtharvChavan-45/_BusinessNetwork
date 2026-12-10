import { expect, test } from "@playwright/test";
import { login } from "./helpers";

const ROLES: { user: string; heading: RegExp; menu: string[]; hidden: string[] }[] = [
  { user: "superadmin", heading: /Operations dashboard/, menu: ["Users & roles", "System settings", "Blockchain audit", "Monthly closing"], hidden: ["My work"] },
  { user: "admin", heading: /Operations dashboard/, menu: ["Bookings", "Workers", "Assets"], hidden: ["System settings"] },
  { user: "accountant", heading: /Accounting dashboard/, menu: ["Journal entries", "Financial statements", "Reconciliation"], hidden: ["Users & roles"] },
  { user: "f1", heading: /Shareholder dashboard/, menu: ["My shareholding", "Approvals & votes"], hidden: ["Users & roles", "Salaries"] },
  { user: "worker1", heading: /My work/, menu: ["Attendance & leave", "Earnings & salary"], hidden: ["Transactions"] },
  { user: "customer1", heading: /Welcome/, menu: ["My bookings", "Book a service"], hidden: ["Transactions", "Workers"] },
];

for (const r of ROLES) {
  test(`${r.user} sees the right dashboard and menu`, async ({ page }) => {
    await login(page, r.user);
    await expect(page.getByRole("heading", { level: 1 })).toContainText(r.heading);
    const nav = page.getByRole("navigation", { name: "Main" });
    for (const m of r.menu) await expect(nav.getByRole("link", { name: m })).toBeVisible();
    for (const m of r.hidden) await expect(nav.getByRole("link", { name: m, exact: true })).toHaveCount(0);
  });
}

test("multi-role user can switch dashboards", async ({ page }) => {
  await login(page, "f3"); // demo shareholder F3 who also works as a part-time worker
  await expect(page.getByRole("heading", { level: 1 })).toContainText(/Shareholder dashboard/);
  await page.getByLabel("Switch role dashboard").selectOption("WORKER");
  await expect(page.getByRole("heading", { level: 1 })).toContainText(/My work/);
});

test("theme toggle switches to dark mode", async ({ page }) => {
  await login(page, "customer1");
  const html = page.locator("html");
  for (let i = 0; i < 3; i++) {
    if (((await html.getAttribute("class")) ?? "").includes("dark")) break;
    await page.getByRole("button", { name: /^Theme:/ }).click();
  }
  await expect(html).toHaveClass(/dark/);
});
