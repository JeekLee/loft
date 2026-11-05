import { defineConfig, devices } from "@playwright/test";

/** Dedicated server: parallel Orca worktrees must never measure another worker's Vite modules. */
export default defineConfig({
  testDir: "./e2e", testMatch: "precise-mp3.spec.ts", timeout: 30_000,
  use: { baseURL: "http://localhost:5195", ...devices["Desktop Chrome"] },
  webServer: { command: "vite --port 5195 --strictPort", url: "http://localhost:5195", reuseExistingServer: false },
});
