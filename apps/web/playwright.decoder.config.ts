import { defineConfig } from "@playwright/test";

/** Explicit three-engine codec probe; WebKit host setup is documented in the M13 report. */
const port = Number(process.env.LOFT_DECODER_PORT ?? 15274);
export default defineConfig({
  testDir: "./e2e", testMatch: "decoder-delay.spec.ts", outputDir: "test-results/decoder",
  workers: 1, reporter: "list",
  projects: ["chromium", "firefox", "webkit"].map(browserName => ({ name: browserName, use: { browserName: browserName as "chromium" | "firefox" | "webkit" } })),
  use: { baseURL: `http://localhost:${port}` },
  webServer: { command: `vite --port ${port} --strictPort`, url: `http://localhost:${port}`, reuseExistingServer: false },
});
