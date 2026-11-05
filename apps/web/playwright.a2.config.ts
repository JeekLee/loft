import { defineConfig, devices } from "@playwright/test";
import { uiV2Flag } from "./e2e/ui-v2";
const port = 5187;
export default defineConfig({
  outputDir: "test-results/a2-evidence", testDir: "./e2e/measurements", testMatch: "a2-shell.spec.ts", workers: 1,
  metadata: { uiV2: uiV2Flag === "true" }, use: { baseURL: `http://localhost:${port}` },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
  webServer: { command: `vite --port ${port} --strictPort`, url: `http://localhost:${port}`, reuseExistingServer: false,
    env: { VITE_FEATURE_UI_V2: uiV2Flag, VITE_FEATURE_PERFORM: "true", VITE_FEATURE_VOICE: "true", VITE_FEATURE_PLAYBACK: "true", VITE_FEATURE_STUDIOS: "true" } },
});
