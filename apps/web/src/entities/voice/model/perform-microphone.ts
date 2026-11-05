import type { StoreApi } from "zustand/vanilla";

type State = { status: string; mic: string };
/** Small F7 seam; F9's common perform/talkback mic lease replaces this at composition. */
export function suspendPerformMicrophone<S extends State>(options: {
  store: StoreApi<S>; set(enabled: boolean): Promise<unknown>; owner(): string | null;
}) {
  const baseline = options.store.getState().mic === "on";
  const owner = options.owner();
  const ready = options.set(false);
  let restoration: Promise<void> | null = null;
  return { ready, restore(): Promise<void> {
    if (restoration) return restoration;
    const resumeWhenConnected = () => new Promise<void>((resolve, reject) => {
      const resume = () => {
        const status = options.store.getState().status;
        if (options.owner() !== owner || status === "off" || status === "replaced") { off(); resolve(); return; }
        if (status !== "connected") return;
        off();
        Promise.resolve().then(() => options.set(true)).then(() => resolve(), reject);
      };
      const off = options.store.subscribe(resume);
      resume();
    });
    // A failed suspension is already observable through ready, but must not prevent
    // an enabled baseline from being restored. Restoration has its own failure result.
    restoration = (baseline ? ready.then(resumeWhenConnected, resumeWhenConnected) : ready.then(() => {})).catch((error: unknown) => {
      restoration = null; // permit retry after the failed device/room operation
      throw error;
    });
    return restoration;
  } };
}
