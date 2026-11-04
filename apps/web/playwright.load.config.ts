import { defineConfig } from "@playwright/test";

import { LOAD_ORIGIN } from "./e2e/load/origin";

// Load smoke (W9, docs/load-smoke.md): 50 fake clients against the real server jar under the `dev` profile (POST
// /api/dev/login, /actuator/metrics) on a throwaway PostgreSQL. No browser: Playwright is only the TypeScript
// runner that resolves @loft/protocol. Start it with `corepack pnpm load:smoke` from the repo root
// (infra/scripts/load-smoke.sh builds the jar, starts the database and sets the env below).

const serverPort = Number(process.env.LOFT_LOAD_SERVER_PORT ?? 18090);

const required = (name: string): string => {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is not set: run \`corepack pnpm load:smoke\` from the repo root`);
  return value;
};

export default defineConfig({
  testDir: "./e2e/load",
  testMatch: "*.smoke.ts",
  workers: 1,
  reporter: "list",
  // Default run is 60 s of walking plus setup; LOFT_LOAD_SECONDS lengthens it.
  timeout: (Number(process.env.LOFT_LOAD_SECONDS ?? 60) + 120) * 1000,
  use: { baseURL: `http://127.0.0.1:${serverPort}` },
  webServer: {
    command: `java -jar ${required("LOFT_LOAD_SERVER_JAR")}`,
    url: `http://127.0.0.1:${serverPort}/actuator/health`,
    reuseExistingServer: false,
    timeout: 120_000,
    stdout: process.env.LOFT_LOAD_SERVER_LOGS === "1" ? "pipe" : "ignore",
    stderr: "pipe",
    env: {
      SPRING_PROFILES_ACTIVE: "dev",
      SERVER_ADDRESS: "127.0.0.1",
      SERVER_PORT: String(serverPort),
      LOFT_DB_URL: required("LOFT_LOAD_DB_URL"),
      LOFT_DB_USER: "loft",
      LOFT_DB_PASSWORD: "loft",
      LOFT_WS_ALLOWED_ORIGINS: LOAD_ORIGIN,
    },
  },
});
