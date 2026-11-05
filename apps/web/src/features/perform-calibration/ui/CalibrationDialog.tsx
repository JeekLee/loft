import { useEffect, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

import { createCalibrationMeasurement, type CalibrationMeasurement } from "../lib/measurement";
import { saveCalibratedLatency, type CalibratedLatency, type CalibrationDevices } from "../model/storage";

type Props = {
  devices: CalibrationDevices;
  now: () => number;
  onClose(result: CalibratedLatency | null): void;
  createMeasurement?: (devices: CalibrationDevices) => CalibrationMeasurement;
};
export function CalibrationDialog({ devices, now, onClose, createMeasurement = createCalibrationMeasurement }: Props) {
  const { t } = useTranslation();
  const [state, setState] = useState<"ready" | "measuring" | "success" | "failed" | "estimate" | "saveFailed">("ready");
  const [result, setResult] = useState<CalibratedLatency | null>(null);
  const lastEstimate = useRef<number | null>(null);
  const active = useRef<{ session: CalibrationMeasurement; controller: AbortController } | null>(null);
  const cancel = () => {
    active.current?.controller.abort();
    active.current?.session.dispose();
    active.current = null;
  };
  useEffect(() => cancel, []);
  const close = () => { cancel(); onClose(result); };
  const save = (latencyMs: number, method: CalibratedLatency["method"]) => {
    const next = { latencyMs, measuredAt: now(), method };
    if (!saveCalibratedLatency(devices, next)) { setState("saveFailed"); return; }
    setResult(next);
    setState(method === "loopback" ? "success" : "estimate");
  };
  const start = async () => {
    const session = createMeasurement(devices);
    const controller = new AbortController();
    active.current = { session, controller };
    setState("measuring");
    try {
      const measured = await session.measure(controller.signal);
      if (controller.signal.aborted) return;
      if (measured === null) setState("failed");
      else save(measured, "loopback");
    } catch {
      if (!controller.signal.aborted) setState("failed");
    } finally {
      if (!controller.signal.aborted) {
        try { lastEstimate.current = session.estimate(); } catch { /* An unavailable context has no estimate. */ }
      }
      session.dispose();
      if (active.current?.session === session) active.current = null;
    }
  };
  const skip = () => {
    // No permission prompt on skip. A measured input latency is available only after an acquired track.
    const session = createMeasurement(devices);
    try { save(lastEstimate.current ?? session.estimate(), "estimate"); }
    catch { setState("failed"); }
    finally { session.dispose(); }
  };
  const complete = state === "success" || state === "estimate";
  return (
    <Modal title={t("performCalibration.title")} onClose={close}>
      <p className="text-sm text-text-muted">{t("performCalibration.instruction")}</p>
      <p role={state === "failed" || state === "saveFailed" ? "alert" : "status"} className="text-sm text-text">
        {state === "measuring" ? t("performCalibration.measuring") : null}
        {state === "failed" ? t("performCalibration.failed") : null}
        {state === "saveFailed" ? t("performCalibration.saveFailed") : null}
        {complete && result ? t("performCalibration.success", { ms: Math.round(result.latencyMs) }) : null}
      </p>
      {state === "estimate" ? <p className="text-sm text-warm">{t("performCalibration.estimate")}</p> : null}
      {!complete ? (
        <div className="flex flex-wrap gap-3">
          <button type="button" disabled={state === "measuring"} className={buttonClass("primary")} onClick={() => void start()}>
            {t(state === "ready" || state === "measuring" ? "performCalibration.start" : "performCalibration.retry")}
          </button>
          <button type="button" disabled={state === "measuring"} className={buttonClass("secondary")} onClick={skip}>
            {t("performCalibration.skip")}
          </button>
        </div>
      ) : null}
    </Modal>
  );
}
