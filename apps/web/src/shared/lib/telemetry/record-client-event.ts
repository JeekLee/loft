export type ClientEvent = {
  readonly name: string;
  readonly at: number;
  readonly data?: Record<string, unknown>;
};

export type ClientEventRecorder = {
  record(name: string, data?: Record<string, unknown>): void;
  /** Oldest first. */
  events(): readonly ClientEvent[];
};

export type ClientEventRecorderOptions = {
  now: () => number;
  /** Called for every event (dev console); `null` disables logging. */
  log: ((...args: unknown[]) => void) | null;
  /** Ring buffer size, default 200. */
  capacity?: number;
};

type LoftE2EWindow = { __LOFT_E2E__?: { events?: readonly ClientEvent[] } };

const DEFAULT_CAPACITY = 200;

export function createClientEventRecorder(options: ClientEventRecorderOptions): ClientEventRecorder {
  const { now, log, capacity = DEFAULT_CAPACITY } = options;
  const buffer: ClientEvent[] = [];

  const expose = () => {
    if (typeof window === "undefined") return;
    const w = window as unknown as LoftE2EWindow;
    w.__LOFT_E2E__ = { ...w.__LOFT_E2E__, events: buffer };
  };

  return {
    record(name, data) {
      const event: ClientEvent = data === undefined ? { name, at: now() } : { name, at: now(), data };
      buffer.push(event);
      if (buffer.length > capacity) buffer.splice(0, buffer.length - capacity);
      log?.("[loft]", name, event);
      expose();
    },
    events: () => buffer.slice(),
  };
}
