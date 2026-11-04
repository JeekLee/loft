import { clientEnv } from "@/shared/config/client-env";

import { createClientEventRecorder } from "./record-client-event";

export type { ClientEvent, ClientEventRecorder } from "./record-client-event";
export { createClientEventRecorder } from "./record-client-event";

const recorder = createClientEventRecorder({
  now: () => Date.now(),
  // No console output under Vitest: DEV is true there too, and test output must stay clean.
  log: clientEnv.isDev && !clientEnv.isTest ? (...args) => console.debug(...args) : null,
});

/**
 * Records a client diagnostic event (connect, disconnect, rehydrate,
 * out-of-scope event, drift correction, decode failure). Dev mode logs to the
 * console; the last 200 events are kept in memory and exposed as
 * `window.__LOFT_E2E__.events`.
 */
export function recordClientEvent(name: string, data?: Record<string, unknown>): void {
  recorder.record(name, data);
}
