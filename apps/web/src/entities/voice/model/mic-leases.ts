import { recordClientEvent } from "@/shared/lib/telemetry";

import type { MicState } from "./voice-store";

export type MicLeaseResult = "on" | "denied" | "unavailable" | "error";
export type MicLeaseMode = "capture" | "suspend";
/** result on means ownership acquired, including a successful perform suspension of the M3 track. */
export type MicLease = { result: MicLeaseResult; release(): Promise<void> };
export class MicLeaseRestoreError extends Error {
  constructor(readonly result: Exclude<MicLeaseResult, "on">) {
    super(`Microphone lease restore failed: ${result}`);
  }
}

/** One arbiter per persistent voice session, shared across component/item/track lifetimes. */
export function createMicLeases(mic: { state(): MicState; enable(): Promise<MicState>; disable(): Promise<void> }) {
  const owners = new Map<number, MicLeaseMode>();
  let nextId = 0;
  let epoch = 0;
  let revision = 0;
  let baseline: boolean | null = null;
  let applied: boolean | null = null;
  let pending = Promise.resolve();
  let idle = true;
  const sync = async (generation: number): Promise<MicLeaseResult> => {
    for (;;) {
      if (generation !== epoch) return "unavailable";
      // Another queued reconciliation may already have restored and cleared this ownership cycle.
      if (owners.size === 0 && baseline === null) return "on";
      const current = revision;
      const mode = [...owners.values()].at(-1);
      const desired = mode ? mode === "capture" : baseline === true;
      let result: MicLeaseResult = "on";
      try {
        const state = mic.state();
        if (applied !== desired || (state === "on") !== desired || state === "pending") {
          if (desired) {
            const value = await mic.enable();
            result =
              value === "on" || value === "denied" || value === "unavailable" || value === "error"
                ? value
                : "unavailable";
          } else await mic.disable();
          applied = result === "on" ? desired : null;
        }
      } catch {
        applied = null;
        result = "error";
      }
      if (generation !== epoch) return "unavailable";
      // A newer owner may have arrived during a permission prompt or restoration. Reconcile its intent.
      if (current !== revision) continue;
      if (result === "on" && owners.size === 0) baseline = null;
      return result;
    }
  };
  const enqueue = (generation: number) => {
    const start = idle;
    idle = false;
    const result = start ? sync(generation) : pending.then(() => sync(generation));
    const tail = result.then(() => {
      if (pending === tail) idle = true;
    });
    pending = tail;
    return result;
  };
  return {
    async acquire(
      owner: "talkback" | "perform",
      mode: MicLeaseMode = owner === "perform" ? "suspend" : "capture",
    ): Promise<MicLease> {
      if (baseline === null) {
        baseline = mic.state() === "on";
        applied = baseline;
      }
      const generation = epoch;
      const id = ++nextId;
      owners.set(id, mode);
      revision++;
      let result = await enqueue(generation);
      let releaseTask: Promise<void> | null = null;
      const release = (): Promise<void> => {
        if (releaseTask) return releaseTask;
        if (generation !== epoch) return Promise.resolve();
        owners.delete(id);
        revision++;
        releaseTask = enqueue(generation).then((restored) => {
          if (generation === epoch && restored !== "on") {
            recordClientEvent("voice_mic_lease_restore_failed", { owner, result: restored });
            throw new MicLeaseRestoreError(restored);
          }
        });
        return releaseTask;
      };
      if (result !== "on") {
        // Failure still owns cleanup. The returned typed result tells the caller to release its server/UI hold.
        try {
          await release();
        } catch {
          result = "error";
        }
      }
      return { result, release };
    },
    async setUserEnabled(enabled: boolean): Promise<MicState> {
      const generation = epoch;
      baseline = enabled;
      revision++;
      const result = await enqueue(generation);
      if (generation === epoch && owners.size === 0) baseline = null;
      if (!enabled && generation === epoch && result !== "on") throw new MicLeaseRestoreError(result);
      return mic.state();
    },
    reset() {
      epoch++;
      revision++;
      owners.clear();
      baseline = null;
      applied = null;
    },
  };
}
