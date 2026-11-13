import { fileURLToPath } from "node:url";

// What a plain `corepack pnpm e2e:live` runs (M21 L). Read by playwright.live.config.ts (server/Vite env) and by the
// specs (which URLs to use), so both sides agree. Opt-ins and their reasons: e2e/live/README.md.

/**
 * SoundCloud lookups (oEmbed, on.soundcloud.com short links) go to the in-process fake provider by default
 * (`soundcloud-provider.ts`, wired through the server's own `loft.playback.soundcloud.*` transport overrides, so the
 * server code path is the production one). The real soundcloud.com is opt-in: an external service whose rate limits
 * and 4xx are outside our control (M18 LAUNCH-1 failed on a real-provider 400).
 *   LOFT_E2E_SOUNDCLOUD_REAL=1        real provider (release check)
 *   LOFT_E2E_SOUNDCLOUD_FAKE=false    same, older spelling
 */
export const SOUNDCLOUD_REAL =
  process.env.LOFT_E2E_SOUNDCLOUD_REAL === "1" || process.env.LOFT_E2E_SOUNDCLOUD_FAKE === "false";

/** A track the provider in use knows: the fake's fixture, or a public track on the real soundcloud.com. */
export const SOUNDCLOUD_TRACK_URL = SOUNDCLOUD_REAL
  ? "https://soundcloud.com/forss/flickermood"
  : "https://soundcloud.com/loft-e2e/library-track";

/**
 * The live server's log, always written (Spring Boot file logging, size-capped rolling: at most ~40 MB) under the
 * run's output directory; its tail goes into a failed test's diagnostics (support/diagnostics.ts). stdout stays
 * silent unless LOFT_E2E_SERVER_LOGS=1.
 */
export const SERVER_LOG = fileURLToPath(new URL("../../../test-results/live/server/server.log", import.meta.url));
