export interface ClientEnv {
  /** WebSocket endpoint of the Loft server (`/ws`). */
  readonly wsUrl: string;
  /** True in the Vite dev server (`import.meta.env.DEV`). */
  readonly isDev: boolean;
  /** True under Vitest (`import.meta.env.MODE === "test"`). */
  readonly isTest: boolean;
  /** Build-time feature flags (see `ClientFeatures`). */
  readonly features: ClientFeatures;
}

/**
 * Unfinished user-visible features stay dark in production (parallel rule 11, M4 ruling R18): each is a
 * build-time `VITE_FEATURE_<NAME>`, on only when exactly `"true"`. `.env.development` (dev server, hermetic
 * and live e2e) and `.env.test` (Vitest) turn them on; the production build sets none.
 */
export interface ClientFeatures {
  /** M4 studio screens: settings 작업실, home notice cards, `/admin`. */
  readonly studios: boolean;
}

export interface RawClientEnv {
  readonly VITE_WS_URL?: string;
  readonly VITE_FEATURE_STUDIOS?: string;
}

export function resolveFeatures(raw: RawClientEnv): ClientFeatures {
  return { studios: raw.VITE_FEATURE_STUDIOS === "true" };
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
  get features() {
    return resolveFeatures(import.meta.env);
  },
};
