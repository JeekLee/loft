import { useEffect, useSyncExternalStore } from "react";

import { clientEnv } from "@/shared/config/client-env";

import { installCalibrationDebugHook } from "../lib/measurement";
import { closeCalibration, getDialog, subscribeDialog } from "../model/dialog";
import { CalibrationDialog } from "./CalibrationDialog";

/** Mounted once at the app composition root, shared by settings and queue-add (F9). */
export function CalibrationHost({ now }: { now: () => number }) {
  const request = useSyncExternalStore(subscribeDialog, getDialog);
  useEffect(() => {
    if (!clientEnv.features.perform) return;
    const removeHook = installCalibrationDebugHook();
    return () => { removeHook(); closeCalibration(null); };
  }, []);
  if (!clientEnv.features.perform || !request) return null;
  return <CalibrationDialog devices={request.devices} now={now} onClose={closeCalibration} />;
}
