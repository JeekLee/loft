import { defineConfig } from "@playwright/test";

import { LOAD_ADMIN_EMAIL, LOAD_ORIGIN } from "./e2e/load/origin";

// Load smokes (docs/load-smoke.md): fake clients against the real server jar under the `dev` profile (POST
// /api/dev/login, /actuator/metrics) on a throwaway PostgreSQL. No browser: Playwright is only
// the TypeScript runner that resolves @loft/protocol. One smoke per run, so each gets a fresh server and building:
// `corepack pnpm load:smoke` (world, W9: 50 clients) or `corepack pnpm load:smoke:studios` (M4 S8: 4 studios × 8 +
// 10 in the corridors) from the repo root (infra/scripts/load-smoke.sh builds the jar, starts the database and sets
// the env below).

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
    url: `http://127.0.0.1:${serverPort}/actuator/health/liveness`,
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
      // Redis has no auth consumer yet; isolate it and wait for application liveness.
      LOFT_REDIS_HOST: "127.0.0.1",
      LOFT_REDIS_PORT: required("LOFT_TEST_REDIS_PORT"),
      LOFT_REDIS_PASSWORD: required("LOFT_TEST_REDIS_PASSWORD"),
        LOFT_JWT_ACTIVE_KID: "disposable-test-key",
        LOFT_JWT_PREVIOUS_KID: "",
        LOFT_JWT_PREVIOUS_SECRET_B64: "",
        LOFT_AUTH_TRUSTED_PROXIES: "",
        LOFT_JWT_ACTIVE_SECRET_B64: required("LOFT_TEST_JWT_SECRET_B64"),
      LOFT_REDIS_CONNECT_TIMEOUT: "250ms",
      LOFT_REDIS_COMMAND_TIMEOUT: "250ms",
      LOFT_DB_PASSWORD: "loft",
      LOFT_WS_ALLOWED_ORIGINS: LOAD_ORIGIN,
      // The studio smoke's admin (approves its two studios). The dev profile supplies the test login.
      LOFT_ADMIN_BOOTSTRAP_EMAIL: LOAD_ADMIN_EMAIL,
      // The dev profile turns M3 voice on, which needs LiveKit credentials to start; no LiveKit runs here (tokens are
      // only signed locally, like e2e:live's placeholders). Voice stays on so the hearing work is part of the load.
      LOFT_VOICE_LIVEKIT_URL: "ws://127.0.0.1:7880",
      LOFT_VOICE_LIVEKIT_API_KEY: "load-placeholder-key",
      LOFT_VOICE_LIVEKIT_API_SECRET: "load-placeholder-secret-not-a-real-one",
    },
  },
});
