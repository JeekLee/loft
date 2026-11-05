import { useState } from "react";

import { useInputDevices } from "@/entities/voice";
import { clientEnv } from "@/shared/config/client-env";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import { currentCalibrationDevices } from "../lib/measurement";
import { openCalibration } from "../model/dialog";
import { getCalibratedLatency } from "../model/storage";

export function CalibrationSettingsRow() {
  const { selectedId } = useInputDevices();
  const { t } = useTranslation();
  const [, refresh] = useState(0);
  if (!clientEnv.features.perform) return null;
  const devices = currentCalibrationDevices(selectedId);
  const result = getCalibratedLatency(devices);
  return (
    <div className="flex flex-wrap items-center gap-3">
      <div className="min-w-0 flex-1 text-sm text-text-muted">
        <p>{t("performCalibration.row")}</p>
        <p>{result ? t("performCalibration.value", { ms: Math.round(result.latencyMs) }) : t("performCalibration.unset")}</p>
        {result?.method === "estimate" ? <p className="text-warm">{t("performCalibration.estimate")}</p> : null}
      </div>
      <button type="button" className={buttonClass("secondary")} onClick={() => {
        void openCalibration(devices).then(() => refresh((v) => v + 1));
      }}>
        {t("performCalibration.recalibrate")}
      </button>
    </div>
  );
}
