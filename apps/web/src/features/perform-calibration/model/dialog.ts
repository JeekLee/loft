import { clientEnv } from "@/shared/config/client-env";
import type { CalibratedLatency, CalibrationDevices } from "./storage";

type Request = { devices: CalibrationDevices; resolve: (result: CalibratedLatency | null) => void };
let request: Request | null = null;
const listeners = new Set<() => void>();
export const subscribeDialog = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const getDialog = () => request;
export function closeCalibration(result: CalibratedLatency | null) {
  const previous = request;
  request = null;
  listeners.forEach((listener) => listener());
  previous?.resolve(result);
}
/** Resolves on dialog close. null means cancelled (or feature disabled); skip returns method 'estimate'. */
export function openCalibration(devices: CalibrationDevices): Promise<CalibratedLatency | null> {
  if (!clientEnv.features.perform) return Promise.resolve(null);
  if (request) return Promise.resolve(null);
  return new Promise((resolve) => {
    request = { devices: { ...devices }, resolve };
    listeners.forEach((listener) => listener());
  });
}
