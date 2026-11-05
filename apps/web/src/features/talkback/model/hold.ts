import { MicLeaseRestoreError, type MicLease, type MicLeaseResult } from "@/entities/voice";

/** Controllers own their UI/server hold; the persistent voice session owns all device arbitration. */
export function createTalkbackHold(mic: {
  acquire(): Promise<MicLease>;
  send(holding: boolean): void;
  feedback(result: Exclude<MicLeaseResult, "on">, phase: "enable" | "restore"): void;
}) {
  let current: { lease: MicLease | null } | null = null;
  let pending = Promise.resolve();
  const track = (task: Promise<void>) => {
    pending = Promise.all([pending, task]).then(() => {});
  };
  const restore = async (lease: MicLease) => {
    try {
      await lease.release();
    } catch (error) {
      mic.feedback(error instanceof MicLeaseRestoreError ? error.result : "error", "restore");
    }
  };
  return {
    press() {
      if (current) return;
      const owner = { lease: null as MicLease | null };
      current = owner;
      mic.send(true);
      track(
        (async () => {
          let lease: MicLease;
          try {
            lease = await mic.acquire();
          } catch {
            if (current === owner) {
              current = null;
              mic.send(false);
            }
            mic.feedback("error", "enable");
            return;
          }
          if (lease.result !== "on") {
            if (current === owner) {
              current = null;
              mic.send(false);
            }
            mic.feedback(lease.result, "enable");
            await restore(lease);
          } else if (current !== owner) await restore(lease);
          else owner.lease = lease;
        })(),
      );
    },
    release() {
      if (!current) return;
      const owner = current;
      current = null;
      mic.send(false);
      if (owner.lease) track(restore(owner.lease));
    },
    settled: () => pending,
  };
}
