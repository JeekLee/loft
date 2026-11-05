import type { StoreApi } from "zustand/vanilla";

type State = { status: string; mic: string };
/** Small F7 seam; F9's common perform/talkback mic lease replaces this at composition. */
export function suspendPerformMicrophone<S extends State>(options: {
  store: StoreApi<S>; set(enabled: boolean): Promise<unknown>; owner(): string | null;
}) {
  const baseline = options.store.getState().mic === "on";
  const owner = options.owner();
  const ready = options.set(false);
  let restored = false;
  return { ready, restore() {
    if (restored) return;
    restored = true;
    if (!baseline) return;
    void ready.then(() => {
      const resume = () => {
        const status = options.store.getState().status;
        if (options.owner() !== owner || status === "off" || status === "replaced") { off(); return; }
        if (status !== "connected") return;
        off();
        void options.set(true).catch(() => {});
      };
      const off = options.store.subscribe(resume);
      resume();
    }).catch(() => {});
  } };
}
