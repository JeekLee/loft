import type { PerformCalibration } from "@/entities/perform";
import type { PlaybackSession } from "@/entities/playback";
import type { Voice } from "@/entities/voice";
import { currentCalibrationDevices, getCalibratedLatency, openCalibration } from "@/features/perform-calibration";

import { t } from "@/shared/lib/i18n";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { showToast } from "@/shared/ui/toast";

import type { PerformAudioPorts } from "./perform-binding";

/** F7 is the remaining port; all timeline, voice gain/permission, and calibration operations are real. */
export type PerformVoicePorts = Pick<PerformAudioPorts, "sender" | "receiver">;
export function createBrowserPerformAudio(
  playback: PlaybackSession,
  voice: Voice | null,
  transport?: PerformVoicePorts,
): PerformAudioPorts {
  return {
    anchor: () => (playback.alignmentAvailable() ? playback.songAnchor() : null),
    sender: transport?.sender,
    receiver: transport?.receiver,
    setDucking: (factor) => voice?.setDucking(factor),
    setGainOverride: (identity, gain) => voice?.setGainOverride(identity, gain),
    requestMicPermission: () => {
      if (!voice) return;
      void voice
        .requestMicPermission()
        .then((result) => {
          if (result !== "granted") showToast(t(`voice.mic.toast.${result}`), "error");
        })
        .catch(() => {
          recordClientEvent("perform_mic_permission_failed");
          showToast(t("voice.mic.toast.error"), "error");
        });
    },
  };
}
export function createBrowserPerformCalibration(voice: Voice | null): PerformCalibration {
  const devices = () => currentCalibrationDevices(voice?.store.getState().selectedInputId ?? null);
  return {
    getLatency: () => getCalibratedLatency(devices())?.latencyMs ?? null,
    open: async () => {
      const selected = devices();
      const result = await openCalibration(selected);
      const current = devices();
      return (
        result !== null &&
        selected.inputDeviceId === current.inputDeviceId &&
        selected.outputDeviceId === current.outputDeviceId
      );
    },
  };
}
