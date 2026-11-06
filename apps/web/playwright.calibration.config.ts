import { defineConfig } from "@playwright/test";
import base from "./playwright.config";

const port = Number(process.env.LOFT_E2E_PORT ?? 5188);
const baseURL = `http://localhost:${port}`;

/** Isolated server: never accidentally reuse another worktree's flag-off Vite. */
export default defineConfig({
  ...base,
  testMatch: "perform-calibration.spec.ts",
  metadata: { performCalibration: true },
  use: { ...base.use, baseURL },
  webServer: {
    command: `vite --port ${port} --strictPort`,
    url: baseURL,
    reuseExistingServer: false,
    env: { VITE_FEATURE_PERFORM: "true", VITE_FEATURE_VOICE: "true" },
  },
});
