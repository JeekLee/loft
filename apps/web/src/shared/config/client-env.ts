export interface ClientEnv {
  /** WebSocket endpoint of the Loft server (`/ws`). */
  readonly wsUrl: string;
  /** True in the Vite dev server (`import.meta.env.DEV`). */
  readonly isDev: boolean;
  /** True under Vitest (`import.meta.env.MODE === "test"`). */
  readonly isTest: boolean;
  /**
   * True in the production build (`import.meta.env.MODE === "production"`). Test hooks that must never ship
   * (`window.__loftVoice`, M3 V6) install only when this is false: dev server, hermetic and live e2e.
   */
  readonly isProduction: boolean;
  /** Build-time feature flags (see `ClientFeatures`). */
  readonly features: ClientFeatures;
}

/**
 * Unfinished user-visible features stay dark in production (parallel rule 11, M4 ruling R18): each is a
 * build-time `VITE_FEATURE_<NAME>`, on only when exactly `"true"`. `.env.development` (dev server, hermetic
 * and live e2e) and `.env.test` (Vitest) turn them on; the production image turns a shipped one on in the build stage
 * of `apps/web/Dockerfile` (studios since M4, voice since M3 F1, playback since M5, perform since M6), never in `.env.production` (`.dockerignore` drops it).
 */
export interface ClientFeatures {
  /** M8 UI foundation, dark in production until A5. */
  /** M4 studio screens: board application, studio computer, home notice cards, `/admin`. */
  readonly studios: boolean;
  readonly bagLibrary: boolean;
  readonly studioPlaylist: boolean;
  readonly friends: boolean;
  readonly notifications: boolean;
  /** M12 studio management surfaces, dark until the final GO. */
  readonly studioManagement: boolean;
  readonly studioDesigns: boolean;
  readonly studioNotices: boolean;
  /**
   * M3 voice and safety (ruling R17): the LiveKit connection and token fetch (`entities/voice`), and V7's mic
   * button, speaking ring, people-tab menu and settings sections. Off: no voice code runs at all.
   */
  readonly voice: boolean;
  /**
   * M5 queue and synced playback (ruling R16): the playback engine (`entities/playback`: state, sync, SoundCloud and
   * mp3 players, hall music) and every playback screen. Off: no playback code runs, no audio, no `RequestPlayback`.
   */
  readonly playback: boolean;
  /**
   * M6 singing: queue checkbox, calibration, aligned voice/precise playback, talkback.
   * Shipped on in the production image together with the server perform flag.
   */
  readonly perform: boolean;
}

export interface RawClientEnv {
  readonly VITE_WS_URL?: string;
  readonly VITE_FEATURE_FRIENDS?: string;
  readonly VITE_FEATURE_NOTIFICATIONS?: string;
  readonly VITE_FEATURE_BAG_LIBRARY?: string;
  readonly VITE_FEATURE_STUDIO_PLAYLIST?: string;
  readonly VITE_FEATURE_STUDIOS?: string;
  readonly VITE_FEATURE_STUDIO_MGMT?: string;
  readonly VITE_FEATURE_STUDIO_DESIGNS?: string;
  readonly VITE_FEATURE_STUDIO_NOTICES?: string;
  readonly VITE_FEATURE_VOICE?: string;
  readonly VITE_FEATURE_PLAYBACK?: string;
  readonly VITE_FEATURE_PERFORM?: string;
}

export function resolveFeatures(raw: RawClientEnv): ClientFeatures {
  return {
    friends: raw.VITE_FEATURE_FRIENDS === "true",
    notifications: raw.VITE_FEATURE_NOTIFICATIONS === "true",
    bagLibrary: raw.VITE_FEATURE_BAG_LIBRARY === "true",
    studioPlaylist: raw.VITE_FEATURE_STUDIO_PLAYLIST === "true",
    studios: raw.VITE_FEATURE_STUDIOS === "true",
    studioManagement: raw.VITE_FEATURE_STUDIO_MGMT === "true",
    studioDesigns: raw.VITE_FEATURE_STUDIO_DESIGNS === "true",
    studioNotices: raw.VITE_FEATURE_STUDIO_NOTICES === "true",
    voice: raw.VITE_FEATURE_VOICE === "true",
    playback: raw.VITE_FEATURE_PLAYBACK === "true",
    perform: raw.VITE_FEATURE_PERFORM === "true",
  };
}

/**
 * The only place that turns build-time env values into app config.
 * Everything else imports `clientEnv` instead of touching `import.meta.env`.
 */
export function resolveClientEnv(raw: RawClientEnv, origin: string): Pick<ClientEnv, "wsUrl"> {
  const wsUrl = raw.VITE_WS_URL || `${origin.replace(/^http/, "ws")}/ws`;
  return { wsUrl };
}

/**
 * Values are resolved on access, so importing this module never touches
 * `location` (safe in node-env tests that don't stub it).
 */
export const clientEnv: ClientEnv = {
  get wsUrl() {
    const raw: RawClientEnv = import.meta.env;
    if (raw.VITE_WS_URL) {
      return raw.VITE_WS_URL;
    }
    return resolveClientEnv(raw, location.origin).wsUrl;
  },
  get isDev() {
    return import.meta.env.DEV;
  },
  get isTest() {
    return import.meta.env.MODE === "test";
  },
  get isProduction() {
    return import.meta.env.MODE === "production";
  },
  get features() {
    return resolveFeatures(import.meta.env);
  },
};

/**
 * `import.meta.env.MODE === "production"` as a plain constant (not a getter like `clientEnv.isProduction`), so Vite
 * folds it to `true` in the production build and the bundler drops code behind `if (!IS_PRODUCTION_BUILD)`. For test
 * and debug levers that must not ship at all (M3 final review M8), not for behaviour.
 */
export const IS_PRODUCTION_BUILD: boolean = import.meta.env.MODE === "production";
