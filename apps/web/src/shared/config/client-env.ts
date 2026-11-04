export interface ClientEnv {
  /** WebSocket endpoint of the Loft server (`/ws`). */
  readonly wsUrl: string;
}

export interface RawClientEnv {
  readonly VITE_WS_URL?: string;
}

/**
 * The only place that turns build-time env values into app config.
 * Everything else imports `clientEnv` instead of touching `import.meta.env`.
 */
export function resolveClientEnv(raw: RawClientEnv, origin: string): ClientEnv {
  const wsUrl = raw.VITE_WS_URL ? raw.VITE_WS_URL : `${origin.replace(/^http/, "ws")}/ws`;
  return { wsUrl };
}

export const clientEnv: ClientEnv = resolveClientEnv(import.meta.env, location.origin);
