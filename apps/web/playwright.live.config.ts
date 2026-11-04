import { fileURLToPath } from "node:url";

import { defineConfig, devices } from "@playwright/test";

// Live end-to-end run: the real server (Spring profile `e2e`, which enables POST /api/dev/login) on a
// throwaway PostgreSQL, behind the Vite dev proxy. Start it with `corepack pnpm e2e:live` from the repo
// root (infra/scripts/e2e-live.sh): that script starts the database, builds the server jar and sets
// LOFT_E2E_DB_URL / LOFT_E2E_SERVER_JAR and picks free ports, so it never collides with `pnpm dev` (8080/5173).

const serverPort = Number(process.env.LOFT_E2E_SERVER_PORT ?? 18080);
const webPort = Number(process.env.LOFT_E2E_WEB_PORT ?? 15173);
const baseURL = `http://localhost:${webPort}`;
const backendURL = `http://localhost:${serverPort}`;

const required = (name: string): string => {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is not set: run \`corepack pnpm e2e:live\` from the repo root`);
  return value;
};

export default defineConfig({
  testDir: "./e2e/live",
  // One server and one database: run the scenarios one after another.
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? "github" : "list",
  use: { baseURL, trace: "retain-on-failure" },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
  webServer: [
    {
      command: `java -jar ${required("LOFT_E2E_SERVER_JAR")}`,
      url: `${backendURL}/actuator/health`,
      reuseExistingServer: false,
      timeout: 120_000,
      stdout: "pipe",
      env: {
        SPRING_PROFILES_ACTIVE: "e2e",
        SERVER_PORT: String(serverPort),
        LOFT_DB_URL: required("LOFT_E2E_DB_URL"),
        LOFT_DB_USER: process.env.LOFT_E2E_DB_USER ?? "loft",
        LOFT_DB_PASSWORD: process.env.LOFT_E2E_DB_PASSWORD ?? "loft",
        // The browser's origin is the Vite page; the proxy keeps it on the WebSocket handshake.
        LOFT_WS_ALLOWED_ORIGINS: baseURL,
      },
    },
    {
      command: `vite --port ${webPort} --strictPort`,
      cwd: fileURLToPath(new URL(".", import.meta.url)),
      url: baseURL,
      reuseExistingServer: false,
      env: { LOFT_DEV_BACKEND_URL: backendURL },
    },
  ],
});
