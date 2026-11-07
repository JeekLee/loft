import { useState } from "react";
import { usePerform } from "@/entities/perform";
import { features } from "@/shared/config/features";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { useTranslation } from "@/shared/lib/i18n";
import { useTouchPrimary } from "@/shared/lib/media";
import { recordClientEvent } from "@/shared/lib/telemetry";

export function useUploadPerform() {
  const calibration = usePerform()?.calibration;
  const touchPrimary = useTouchPrimary();
  const performUnavailable = touchPrimary || !detectBrowserSupport(globalThis).perform.supported;
  const [performId, setPerformId] = useState<string | null>(null);
  const [calibrating, setCalibrating] = useState(false);
  const [calibrationFailed, setCalibrationFailed] = useState(false);
  return { calibration, performUnavailable, performId, setPerformId, calibrating, setCalibrating, calibrationFailed, setCalibrationFailed };
}

export function UploadPerform({ upload, pending, state }: { upload: { id: string; title: string; lyricsKind: string }; pending: boolean; state: ReturnType<typeof useUploadPerform> }) {
  const { t } = useTranslation();
  const { calibration, performUnavailable, performId, setPerformId, calibrating, setCalibrating, setCalibrationFailed } = state;
  return <>
              {features.perform ? (
                <label
                  data-upload-perform
                  title={upload.lyricsKind !== "LRC" ? t("perform.add.needsLrc") : undefined}
                  className="flex min-h-10 items-center gap-2 text-sm text-text"
                >
                  <input
                    type="checkbox"
                    checked={performId === upload.id}
                    disabled={performUnavailable || upload.lyricsKind !== "LRC" || calibrating || pending}
                    aria-label={t("perform.add.label", { title: upload.title })}
                    onChange={() => {
                      if (performUnavailable) return;
                      setCalibrationFailed(false);
                      if (performId === upload.id) {
                        setPerformId(null);
                        return;
                      }
                      if (!calibration) return;
                      if (calibration.getLatency() !== null) {
                        setPerformId(upload.id);
                        return;
                      }
                      setCalibrating(true);
                      void calibration.open().then((saved) => {
                        if (saved && calibration.getLatency() !== null) setPerformId(upload.id);
                      }).catch(() => {
                        recordClientEvent("perform_calibration_open_failed");
                        setCalibrationFailed(true);
                      }).finally(() => setCalibrating(false));
                    }}
                    className="size-4 accent-primary"
                  />
                  {t("playback.add.perform")}
                  {performUnavailable ? <span data-upload-notice className="text-sm text-text-muted">{t("perform.phoneOnly")}</span> : null}
                </label>
              ) : null}
  </>;
}
