import { fileURLToPath } from "node:url";

import { defineConfig, devices } from "@playwright/test";

import { E2E_ADMIN_EMAIL } from "./e2e/live/admin-email";
import { startSoundCloudProvider } from "./e2e/live/soundcloud-provider";
import { fakeToneWav } from "./e2e/live/fake-tone";

// Live end-to-end run: the real server (Spring profile `e2e`, which enables POST /api/dev/login) on a
// throwaway PostgreSQL, behind the Vite dev proxy. Start it with `corepack pnpm e2e:live` from the repo
// root (infra/scripts/e2e-live.sh): that script starts the database, builds the server jar and sets
// LOFT_E2E_DB_URL / LOFT_E2E_SERVER_JAR and picks free ports, so it never collides with `pnpm dev` (8080/5173).

const serverPort = Number(process.env.LOFT_E2E_SERVER_PORT ?? 18080);
const webPort = Number(process.env.LOFT_E2E_WEB_PORT ?? 15173);
const baseURL = `http://localhost:${webPort}`;
// Test-only paired flag override; unset keeps notifications on. Run the legacy scenario with:
// LOFT_E2E_NOTIFICATIONS=false corepack pnpm e2e:live notifications-flag-off.live.spec.ts
const notifications = process.env.LOFT_E2E_NOTIFICATIONS === "false" ? "false" : "true";
// 127.0.0.1, not localhost: the server binds only there (SERVER_ADDRESS below).
const backendURL = `http://127.0.0.1:${serverPort}`;

const required = (name: string): string => {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is not set: run \`corepack pnpm e2e:live\` from the repo root`);
  return value;
};

const soundCloudProvider = process.env.LOFT_E2E_SOUNDCLOUD_FAKE === "true" ? await startSoundCloudProvider() : {};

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
      url: `${backendURL}/actuator/health`,
      reuseExistingServer: false,
      timeout: 120_000,
      // The Spring log only on request (LOFT_E2E_SERVER_LOGS=1), e.g. when the server does not start.
      stdout: process.env.LOFT_E2E_SERVER_LOGS === "1" ? "pipe" : "ignore",
      stderr: "pipe",
      env: {
        // Also turns loft.features.studios (and voice) on: rule 11 / Ruling R18 (application-e2e.yml).
        // The opt-in load uses the same local-only metrics exposure as playwright.load.config.ts.
        ...soundCloudProvider,
        SPRING_PROFILES_ACTIVE: process.env.LOFT_PERFORM_LOAD === "true" ? "dev,e2e" : "e2e",
        // Loopback only: this profile enables POST /api/dev/login, and this host also runs production.
        SERVER_ADDRESS: "127.0.0.1",
        SERVER_PORT: String(serverPort),
        // Context.close can bypass pagehide: expire those unexpected drops between specs (R34).
        // Production keeps application.yml's 10 minutes.
        LOFT_WORLD_GRACE: "20s",
        LOFT_FEATURES_NOTIFICATIONS: notifications,
        // R36: leave-grace stays at application.yml's production 10 s for intentional-exit.spec.
        LOFT_DB_URL: required("LOFT_E2E_DB_URL"),
        LOFT_DB_USER: process.env.LOFT_E2E_DB_USER ?? "loft",
        LOFT_DB_PASSWORD: process.env.LOFT_E2E_DB_PASSWORD ?? "loft",
        // The browser's origin is the Vite page; the proxy keeps it on the WebSocket handshake.
        LOFT_WS_ALLOWED_ORIGINS: baseURL,
        // The admin of the studio scenarios (M4 S8): dev login with this email becomes ADMIN, as in production.
        LOFT_ADMIN_BOOTSTRAP_EMAIL: E2E_ADMIN_EMAIL,
        // M3 V9: the run's throwaway LiveKit (e2e-live.sh). The e2e profile turns loft.features.voice on.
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
      // Rule 11 / Ruling R18: unfinished features are on in e2e:live.
      env: {
        LOFT_DEV_BACKEND_URL: backendURL,
        VITE_FEATURE_STUDIOS: "true", VITE_FEATURE_STUDIO_MGMT: "true",
        VITE_FEATURE_NOTIFICATIONS: notifications,
        VITE_FEATURE_VOICE: "true",
        VITE_FEATURE_PLAYBACK: "true",
      },
    },
  ],
});
