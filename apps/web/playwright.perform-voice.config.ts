import { defineConfig, devices } from "@playwright/test";
export default defineConfig({
  testDir: "./e2e/measurements", testMatch: "perform-voice.spec.ts", timeout: 45000,
  use: { baseURL: "http://localhost:5197", ...devices["Desktop Chrome"],
    launchOptions: { args: ["--autoplay-policy=no-user-gesture-required", "--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream"] } },
  webServer: { command: "VITE_FEATURE_PERFORM=true vite --port 5197 --strictPort", url: "http://localhost:5197", reuseExistingServer: false },
});
