import { defineConfig, devices } from "@playwright/test";

import { uiV2Flag } from "./e2e/ui-v2";

const port = 5173;
const baseURL = `http://localhost:${port}`;

export default defineConfig({
  testDir: "./e2e",
  outputDir: `test-results/hermetic-ui-v2-${uiV2Flag}`,
  metadata: { uiV2: uiV2Flag === "true" },
  // Hermetic: no server (pages stub /api with page.route). e2e/live runs with playwright.live.config.ts,
  // e2e/load with playwright.load.config.ts.
  testIgnore: ["live/**", "load/**", "measurements/**"],
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  reporter: process.env.CI ? "github" : "list",
  use: {
    baseURL,
    trace: "on-first-retry",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
  webServer: {
    command: `vite --port ${port} --strictPort`,
    url: baseURL,
    reuseExistingServer: false,
    // Rule 11 / Ruling R18: features are on in the hermetic e2e (production builds set their flags in apps/web/Dockerfile).
    env: { VITE_FEATURE_UI_V2: uiV2Flag, VITE_FEATURE_STUDIOS: "true", VITE_FEATURE_PLAYBACK: "true" },
  },
});
