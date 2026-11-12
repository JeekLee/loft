import { defineConfig, devices } from "@playwright/test";

const port = Number(process.env.LOFT_E2E_PORT ?? 5173);
const baseURL = `http://localhost:${port}`;

export default defineConfig({
  testDir: "./e2e",
  outputDir: "test-results/hermetic",
  // Hermetic: no server (pages stub /api with page.route). e2e/live runs with playwright.live.config.ts,
  // e2e/load with playwright.load.config.ts.
  testIgnore: ["live/**", "load/**", "measurements/**"],
  fullyParallel: true,
  // Concurrent WebGL scenes compete with other Orca worktrees on this host.
  workers: 2,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  reporter: process.env.CI ? "github" : "list",
  use: {
    baseURL,
    trace: "on-first-retry",
  },
  projects: [
    { name: "chromium", use: { ...devices["Desktop Chrome"] } },
    ...(process.env.LOFT_E2E_WEBKIT === "1" ? [
      { name: "webkit-desktop", use: { ...devices["Desktop Safari"] }, testMatch: ["browser-support.spec.ts", "login.spec.ts", "home.spec.ts", "capability-phone-smoke.spec.ts", "soundcloud-hidden.spec.ts", "ios-background.spec.ts"] },
      { name: "webkit-iphone", use: { ...devices["iPhone 15"] }, testMatch: ["browser-support.spec.ts", "login.spec.ts", "home.spec.ts", "capability-phone-smoke.spec.ts", "phone-ios-layout.spec.ts", "soundcloud-hidden.spec.ts", "ios-background.spec.ts"] },
    ] : []),
  ],
  webServer: {
    command: `vite --port ${port} --strictPort`,
    url: baseURL,
    reuseExistingServer: false,
    // Rule 11 / Ruling R18: features are on in the hermetic e2e (production builds set their flags in apps/web/Dockerfile).
    env: { VITE_FEATURE_STUDIO_PLAYLIST: "true", VITE_FEATURE_NOTIFICATIONS: "true", VITE_FEATURE_FRIENDS: "true", VITE_FEATURE_STUDIOS: "true", VITE_FEATURE_STUDIO_MGMT: "true", VITE_FEATURE_PLAYBACK: "true", VITE_FEATURE_PERFORM: "true" },
  },
});
