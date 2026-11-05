import { useEffect, useId, useState } from "react";

import { useInputDevices, useMicState, useVoice } from "@/entities/voice";
import { CalibrationSettingsRow } from "@/features/perform-calibration";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

/**
 * Settings "마이크" (plan default): the input device (persisted by the voice session, used by the mic button) and
 * the note that device names show only after the mic permission, with "권한 허용" until it is granted — the
 * browser prompt only, the mic stays off. Renders nothing without a voice session.
 */
export function MicSection({ calibration = true }: { calibration?: boolean }) {
  const { t } = useTranslation();
  const voice = useVoice();
  const { devices, selectedId } = useInputDevices();
  const mic = useMicState();
  const [asking, setAsking] = useState(false);
  const [switchFailed, setSwitchFailed] = useState(false);
  const selectId = useId();
  const hintId = useId();

  useEffect(() => {
    void voice?.refreshInputDevices();
  }, [voice]);

  if (voice === null) return null;
  if (mic === "unavailable" && devices.length === 0) {
    return <p className="text-sm text-text-muted">{t("settings.mic.unavailable")}</p>;
  }

  // Browsers hide device names until the first permission grant.
  const granted = devices.some((d) => d.label !== "");
  const ask = async () => {
    setAsking(true);
    try {
      await voice.requestMicPermission();
    } finally {
      setAsking(false);
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <label htmlFor={selectId} className="text-sm text-text-muted">
        {t("settings.mic.device")}
      </label>
      <select
        id={selectId}
        value={selectedId ?? ""}
        aria-describedby={granted ? undefined : hintId}
        onChange={(event) => {
          setSwitchFailed(false);
          // A live mic switches at once; a failure (device gone, busy) is said here, not lost (review V7 M6).
          voice.selectInputDevice(event.target.value === "" ? null : event.target.value).catch(() => setSwitchFailed(true));
        }}
        className="min-h-10 w-full rounded-lg border border-border bg-bg px-3 text-sm text-text focus:border-primary focus:outline-none"
      >
        <option value="">{t("settings.mic.default")}</option>
        {devices.map((device, i) => (
          <option key={device.deviceId} value={device.deviceId}>
            {device.label !== "" ? device.label : t("settings.mic.unnamed", { number: i + 1 })}
          </option>
        ))}
      </select>
      {switchFailed ? (
        <p role="alert" className="text-sm text-danger">
          {t("settings.mic.switchFailed")}
        </p>
      ) : null}
      {mic === "denied" ? (
        <p role="alert" className="text-sm text-danger">
          {t("settings.mic.denied")}
        </p>
      ) : null}
      {granted ? null : (
        <div className="flex flex-wrap items-center gap-3">
          <p id={hintId} className="min-w-0 flex-1 text-sm text-text-muted">
            {t("settings.mic.labelsHint")}
          </p>
          <button type="button" onClick={() => void ask()} disabled={asking} className={buttonClass("secondary")}>
            {t(asking ? "settings.mic.granting" : "settings.mic.grant")}
          </button>
        </div>
      )}
      {calibration ? <CalibrationSettingsRow /> : null}
    </div>
  );
}
