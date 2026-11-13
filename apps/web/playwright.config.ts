import { defineConfig, devices } from "@playwright/test";

const port = Number(process.env.LOFT_E2E_PORT ?? 5173);
const baseURL = `http://localhost:${port}`;

// Perform ships ON (M20b). One value for the Vite build flag and for the test process, whose `test.skip` guards
// read `process.env` (M21 F30: setting it only on the webServer silently skipped perform.spec in every gate).
const perform = "true";
process.env.VITE_FEATURE_PERFORM = perform;

export default defineConfig({
  testDir: "./e2e",
  outputDir: "test-results/hermetic",
  // Hermetic: no server (pages stub /api with page.route). e2e/live runs with playwright.live.config.ts,
  // e2e/load with playwright.load.config.ts.
  testIgnore: ["live/**", "load/**", "measurements/**"],
  fullyParallel: true,
  // Concurrent WebGL scenes compete with other Orca worktrees on this host. Gates run the full suite at this value via
  // `corepack pnpm e2e:hermetic` (no `--workers` override); a red run is diagnosed, never rerun (KI-061, M21).
  workers: 2,
  forbidOnly: !!process.env.CI,
  // No local retries (KI-061): a flake is a bug with a root cause. The CI value predates M21; CI is off (TD-002).
  retries: process.env.CI ? 2 : 0,
  reporter: process.env.CI ? "github" : "list",
  use: {
    baseURL,
    // No retries (M21): keep the trace of the failing attempt itself.
    trace: "retain-on-failure",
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
    env: {
      // Exercise perform capability UI in hermetic e2e.
      VITE_FEATURE_PERFORM: perform,
      // M21 F05: no file watcher/HMR (vite.config.ts) — a worktree edit mid-run must not reload pages under test.
      LOFT_E2E_HERMETIC: "1",
      // M21 F29: an un-stubbed /api, /oauth2 or /ws request must never reach a real backend (a `pnpm dev` server on
      // :8080). Port 9 (discard) is privileged, so no unprivileged dev server can listen there: the Vite proxy gets
      // ECONNREFUSED and answers 502, exactly what un-stubbed calls already saw when :8080 was closed. A context
      // catch-all 404 was rejected: it would change those calls' semantics (404 means "feature off" to some
      // clients, e.g. the voice token) and does not see requests served through the fixtures' MSW service worker.
      LOFT_DEV_BACKEND_URL: "http://127.0.0.1:9",
    },
  },
});
