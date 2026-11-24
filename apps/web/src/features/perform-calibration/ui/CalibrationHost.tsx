import { useEffect, useSyncExternalStore } from "react";


import { installCalibrationDebugHook } from "../lib/measurement";
import { closeCalibration, getDialog, subscribeDialog } from "../model/dialog";
import { CalibrationDialog } from "./CalibrationDialog";

/** Mounted once at the app composition root, shared by settings and queue-add (F9). */
export function CalibrationHost({ now }: { now: () => number }) {
  const request = useSyncExternalStore(subscribeDialog, getDialog);
  useEffect(() => {

    const removeHook = installCalibrationDebugHook();
    return () => { removeHook(); closeCalibration(null); };
  }, []);
  if (!request) return null;
  return <CalibrationDialog devices={request.devices} now={now} onClose={closeCalibration} />;
}
