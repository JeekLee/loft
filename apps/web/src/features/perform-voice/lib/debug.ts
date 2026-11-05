import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";

type Snapshot = () => object;
type Debug = { sender?: Snapshot; receiver?: Snapshot };
const debug: Debug = {};
/** Diagnostic snapshots only; no media, calibration overrides or secrets. Compiled out of production. */
export function attachPerformDebug(kind: keyof Debug, snapshot: Snapshot): () => void {
  if (IS_PRODUCTION_BUILD) return () => {};
  const target = globalThis as { __loftPerform?: Debug };
  debug[kind] = snapshot; target.__loftPerform = debug;
  return () => {
    if (debug[kind] === snapshot) delete debug[kind];
    if (!debug.sender && !debug.receiver && target.__loftPerform === debug) delete target.__loftPerform;
  };
}
