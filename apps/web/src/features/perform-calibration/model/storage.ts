import { canReadOutputLatency } from "@/shared/lib/audio";

export type CalibrationDevices = { inputDeviceId?: string | null; outputDeviceId?: string | null };
export type CalibratedLatency = { latencyMs: number; measuredAt: number; method: "loopback" | "estimate" };
export const latencyKey = (devices: CalibrationDevices) =>
  `loft.perform.latency.v1:${devices.inputDeviceId || "default"}|${devices.outputDeviceId || "default"}`;

export function createCalibrationStorage(storage: Pick<Storage, "getItem" | "setItem">) {
  return {
    get(devices: CalibrationDevices): CalibratedLatency | null {
      try {
        const value: unknown = JSON.parse(storage.getItem(latencyKey(devices)) ?? "null");
        if (!value || typeof value !== "object") return null;
        const v = value as Partial<CalibratedLatency>;
        return typeof v.latencyMs === "number" && Number.isFinite(v.latencyMs) && v.latencyMs >= 0 &&
          typeof v.measuredAt === "number" && Number.isFinite(v.measuredAt) &&
          (v.method === "loopback" || v.method === "estimate") ? v as CalibratedLatency : null;
      } catch { return null; }
    },
    set(devices: CalibrationDevices, result: CalibratedLatency): boolean {
      try { storage.setItem(latencyKey(devices), JSON.stringify(result)); return true; }
      catch { return false; }
    },
  };
}

// Access localStorage lazily: browsers may throw even when obtaining the storage object.
const browserStorage = createCalibrationStorage({
  getItem: (key) => globalThis.localStorage.getItem(key),
  setItem: (key, value) => globalThis.localStorage.setItem(key, value),
});
export const getCalibratedLatency = browserStorage.get;
export const saveCalibratedLatency = browserStorage.set;

/** Without a loopback measurement. On Gecko the output latency is never read (KI-066), so the estimate leaves it out. */
export function estimateLatency(
  ctx: { baseLatency?: number; outputLatency?: number }, inputLatency = 0, readOutputLatency = canReadOutputLatency(),
): number {
  const output = readOutputLatency ? (ctx.outputLatency ?? 0) : 0;
  return Math.round(((ctx.baseLatency ?? 0) + output + inputLatency) * 1000);
}
