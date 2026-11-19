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
 * Voice and perform remain build-time switches (M20b B1); messages (M22) is a launch flag until LAUNCH. Voice depends on LiveKit
 * configuration, so environments without it can stay off. Perform depends on voice/LiveKit
 * and browser capabilities (ADR-0021). Each is enabled only by the exact value `"true"`.
 */
export interface ClientFeatures {
  /**
   * M3 voice and safety (ruling R17): the LiveKit connection and token fetch (`entities/voice`), and V7's mic
   * button, speaking ring, people-tab menu and settings sections. Off: no voice code runs at all.
   */
  readonly voice: boolean;
  /**
   * M6 singing: queue checkbox, calibration, aligned voice/precise playback, talkback.
   * Shipped on in the production image together with the server perform flag.
   */
  readonly perform: boolean;
  /**
   * M22 쪽지 (ruling R4): the ✉ HUD button, 쪽지함 window, popover/⋯ item and every message request. Off by default;
   * on in dev, e2e and vitest, and turned on in production at LAUNCH.
   */
  readonly messages: boolean;
  /** M23 studio door signs, independent of gatherings. */
  readonly studioNeon: boolean;
  readonly studioEvents: boolean;
}

export interface RawClientEnv {
  readonly VITE_WS_URL?: string;
  readonly VITE_FEATURE_VOICE?: string;
  readonly VITE_FEATURE_PERFORM?: string;
  readonly VITE_FEATURE_MESSAGES?: string;
  readonly VITE_FEATURE_STUDIO_NEON?: string;
  readonly VITE_FEATURE_STUDIO_EVENTS?: string;
}

export function resolveFeatures(raw: RawClientEnv): ClientFeatures {
  return {
    voice: raw.VITE_FEATURE_VOICE === "true",
    perform: raw.VITE_FEATURE_PERFORM === "true",
    messages: raw.VITE_FEATURE_MESSAGES === "true",
    studioNeon: raw.VITE_FEATURE_STUDIO_NEON === "true",
    studioEvents: raw.VITE_FEATURE_STUDIO_EVENTS === "true",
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
