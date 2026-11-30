import { fileURLToPath } from "node:url";

import { defineConfig, devices } from "@playwright/test";

import { E2E_ADMIN_EMAIL } from "./e2e/live/admin-email";
import { startSoundCloudProvider } from "./e2e/live/soundcloud-provider";
import { fakeToneWav } from "./e2e/live/fake-tone";
import { SERVER_LOG, SOUNDCLOUD_REAL } from "./e2e/live/support/live-env";

// Live end-to-end run: the real server (Spring profile `e2e`, which enables POST /api/dev/login) on a
// throwaway PostgreSQL, behind the Vite dev proxy. Start it with `corepack pnpm e2e:live` from the repo
// root (infra/scripts/e2e-live.sh): that script starts the database, builds the server jar and sets
// LOFT_E2E_DB_URL / LOFT_E2E_SERVER_JAR and picks free ports, so it never collides with `pnpm dev` (8080/5173).

const serverPort = Number(process.env.LOFT_E2E_SERVER_PORT ?? 18080);
const webPort = Number(process.env.LOFT_E2E_WEB_PORT ?? 15173);
const baseURL = `http://localhost:${webPort}`;
// 127.0.0.1, not localhost: the server binds only there (SERVER_ADDRESS below).
const backendURL = `http://127.0.0.1:${serverPort}`;

const required = (name: string): string => {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is not set: run \`corepack pnpm e2e:live\` from the repo root`);
  return value;
};

// SoundCloud lookups use the in-process fake provider unless LOFT_E2E_SOUNDCLOUD_REAL=1 (support/live-env.ts).
const soundCloudProvider = SOUNDCLOUD_REAL ? {} : await startSoundCloudProvider();

export default defineConfig({
  testDir: "./e2e/live",
  outputDir: "test-results/live",
  // One server and one database: run the scenarios one after another.
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? "github" : "list",
  use: { baseURL, trace: "retain-on-failure" },
  projects: [
    {
      name: "chromium",
      grepInvert: /@playlist-phone/u,
      use: {
        ...devices["Desktop Chrome"],
        // M3 V9 voice: a fake microphone playing a steady 440 Hz tone, no permission prompt, and audio that plays
        // without a user gesture (the received RMS is read through Web Audio, e2e/live/voice.spec.ts).
        launchOptions: {
          args: [
            "--use-fake-ui-for-media-stream",
            "--use-fake-device-for-media-stream",
            "--autoplay-policy=no-user-gesture-required",
            `--use-file-for-fake-audio-capture=${fakeToneWav()}`,
          ],
        },
      },
    },
    {
      name: "studio-playlist-phone",
      testMatch: "studio-playlist.live.spec.ts",
      grep: /@playlist-phone/u,
      use: {
        ...devices["Pixel 7"],
        launchOptions: { args: ["--autoplay-policy=no-user-gesture-required", "--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream"] },
      },
    },
  ],
  webServer: [
    {
      command: `java -jar ${required("LOFT_E2E_SERVER_JAR")}`,
      url: `${backendURL}/actuator/health/liveness`,
      reuseExistingServer: false,
      timeout: 120_000,
      // The Spring log only on request (LOFT_E2E_SERVER_LOGS=1), e.g. when the server does not start.
      stdout: process.env.LOFT_E2E_SERVER_LOGS === "1" ? "pipe" : "ignore",
      stderr: "pipe",
      env: {
        // Enables voice for the live harness (application-e2e.yml).
        // The opt-in load uses the same local-only metrics exposure as playwright.load.config.ts.
        ...soundCloudProvider,
        SPRING_PROFILES_ACTIVE: process.env.LOFT_PERFORM_LOAD === "true" ? "dev,e2e" : "e2e",
        // Loopback only: this profile enables POST /api/dev/login, and this host also runs production.
        SERVER_ADDRESS: "127.0.0.1",
        SERVER_PORT: String(serverPort),
        // Context.close can bypass pagehide: expire those unexpected drops between specs (R34).
        // Production keeps application.yml's 10 minutes.
        LOFT_WORLD_GRACE: "20s",
        // R36: leave-grace stays at application.yml's production 10 s for intentional-exit.spec.
        LOFT_DB_URL: required("LOFT_E2E_DB_URL"),
        LOFT_DB_USER: process.env.LOFT_E2E_DB_USER ?? "loft",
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
        LOFT_DB_PASSWORD: process.env.LOFT_E2E_DB_PASSWORD ?? "loft",
        // The browser's origin is the Vite page; the proxy keeps it on the WebSocket handshake.
        LOFT_WS_ALLOWED_ORIGINS: baseURL,
        // The server log, bounded, for failure diagnostics (support/live-env.ts SERVER_LOG).
        LOGGING_FILE_NAME: SERVER_LOG,
        LOGGING_LOGBACK_ROLLINGPOLICY_MAX_FILE_SIZE: "10MB",
        LOGGING_LOGBACK_ROLLINGPOLICY_TOTAL_SIZE_CAP: "40MB",
        LOGGING_LOGBACK_ROLLINGPOLICY_CLEAN_HISTORY_ON_START: "true",
        // The admin of the studio scenarios (M4 S8): dev login with this email becomes ADMIN, as in production.
        LOFT_ADMIN_BOOTSTRAP_EMAIL: E2E_ADMIN_EMAIL,
        // M3 V9: the run's throwaway LiveKit (e2e-live.sh). The e2e profile supplies required LiveKit settings.
        LOFT_VOICE_LIVEKIT_URL: required("LOFT_VOICE_LIVEKIT_URL"),
        LOFT_VOICE_LIVEKIT_API_KEY: required("LOFT_VOICE_LIVEKIT_API_KEY"),
        LOFT_VOICE_LIVEKIT_API_SECRET: required("LOFT_VOICE_LIVEKIT_API_SECRET"),
      },
    },
    {
      command: `vite --port ${webPort} --strictPort`,
      cwd: fileURLToPath(new URL(".", import.meta.url)),
      url: baseURL,
      reuseExistingServer: false,
      // The shipped web configuration: voice (M3) and perform (on in production since M20b, apps/web/Dockerfile) are
      // both on, so a plain e2e:live tests what users get.
      env: {
        LOFT_DEV_BACKEND_URL: backendURL,
      },
    },
  ],
});
