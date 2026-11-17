type OutputStamp = Pick<AudioTimestamp, "contextTime" | "performanceTime">;

/**
 * KI-066: false on Gecko (Firefox), which must never read the audio output latency. There the first read for a graph
 * (`outputLatency`, or `getOutputTimestamp()`, which is `currentTime − outputLatency`) holds the graph monitor while it
 * asks the remote audio server (AudioIPC, cubeb-pulse on Linux) synchronously. If the server's PulseAudio mainloop is
 * inside this graph's render callback at that moment, the callback waits for the graph monitor, the request waits for
 * the mainloop, and the tab deadlocks for good. No moment visible to JS is safe, and Firefox caches the value only
 * after the first non-zero read, so the only fix is not to read it.
 *
 * Feature check, not a UA string: `mozInnerScreenX` exists only in Gecko.
 */
export function canReadOutputLatency(global: object = globalThis): boolean {
  return !("mozInnerScreenX" in global);
}

/**
 * The output clock a SongAnchor maps through. Where the latency can be read it is the engine's
 * `getOutputTimestamp()`; on Gecko it is `{ currentTime, performance.now() }`, i.e. Firefox's own stamp without the
 * `− outputLatency`. The rendered position then stands for the heard one, so everything scheduled on the anchor is heard
 * the output latency later (ADR-0017 "Firefox output clock").
 */
export function outputClock(
  context: Pick<AudioContext, "getOutputTimestamp" | "currentTime">,
  performanceNow: () => number,
  readOutputLatency = canReadOutputLatency(),
): { getOutputTimestamp(): OutputStamp } {
  if (readOutputLatency) return { getOutputTimestamp: () => context.getOutputTimestamp() };
  return { getOutputTimestamp: () => ({ contextTime: context.currentTime, performanceTime: performanceNow() }) };
}
