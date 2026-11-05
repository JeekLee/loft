import { defineConfig } from "@playwright/test";
import base from "./playwright.config";

/** Isolated server: never accidentally reuse another worktree's flag-off Vite. */
export default defineConfig({
  ...base,
  testMatch: "perform-calibration.spec.ts",
  metadata: { performCalibration: true },
  use: { ...base.use, baseURL: "http://localhost:5188" },
  webServer: {
    command: "vite --port 5188 --strictPort",
    url: "http://localhost:5188",
    reuseExistingServer: false,
    env: { VITE_FEATURE_PERFORM: "true", VITE_FEATURE_VOICE: "true" },
  },
});
