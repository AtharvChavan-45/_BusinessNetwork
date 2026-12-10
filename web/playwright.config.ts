import { defineConfig, devices } from "@playwright/test";

/**
 * End-to-end tests against a running stack (web + API with the demo seed).
 * Start the stack first (see RUN_MAC.md), then: npm run test:e2e
 * E2E_BASE_URL defaults to http://localhost:3000.
 */
export default defineConfig({
  testDir: "./e2e",
  timeout: 60_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [["list"], ["html", { open: "never", outputFolder: "playwright-report" }]],
  use: {
    baseURL: process.env.E2E_BASE_URL || "http://localhost:3000",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
