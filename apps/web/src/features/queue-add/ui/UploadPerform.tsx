import { useState } from "react";
import { usePerform } from "@/entities/perform";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { useTouchPrimary } from "@/shared/lib/media";

export function useUploadPerform() {
  const calibration = usePerform()?.calibration;
  const touchPrimary = useTouchPrimary();
  const performUnavailable = touchPrimary || !detectBrowserSupport(globalThis).perform.supported;
  const [performId, setPerformId] = useState<string | null>(null);
  const [calibrating, setCalibrating] = useState(false);
  const [calibrationFailed, setCalibrationFailed] = useState(false);
  return { calibration, performUnavailable, performId, setPerformId, calibrating, setCalibrating, calibrationFailed, setCalibrationFailed };
}
