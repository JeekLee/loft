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
}

export interface RawClientEnv {
  readonly VITE_WS_URL?: string;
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
};

/**
 * `import.meta.env.MODE === "production"` as a plain constant (not a getter like `clientEnv.isProduction`), so Vite
 * folds it to `true` in the production build and the bundler drops code behind `if (!IS_PRODUCTION_BUILD)`. For test
 * and debug levers that must not ship at all (M3 final review M8), not for behaviour.
 */
export const IS_PRODUCTION_BUILD: boolean = import.meta.env.MODE === "production";
