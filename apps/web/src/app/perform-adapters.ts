import type { PerformCalibration } from "@/entities/perform";
import type { PlaybackSession } from "@/entities/playback";
import type { Voice } from "@/entities/voice";
import { createPerformAudibility, createPerformVoiceTransport, startPerformSender, startPerformReceiver } from "@/features/perform-voice";
import { currentCalibrationDevices, getCalibratedLatency, openCalibration } from "@/features/perform-calibration";

import { t } from "@/shared/lib/i18n";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { showToast } from "@/shared/ui/toast";

import type { PerformAudioPorts } from "./perform-binding";

/** Browser composition uses the real transport; tests may replace these lifecycle ports. */
export type PerformVoicePorts = Pick<PerformAudioPorts, "sender" | "receiver">;
export function createBrowserPerformAudio(
  playback: PlaybackSession,
  voice: Voice | null,
  transport?: PerformVoicePorts,
): PerformAudioPorts {
  let sender: ReturnType<typeof startPerformSender> | null = null;
  let receiver: ReturnType<typeof startPerformReceiver> | null = null;
  const failed = () => {
    recordClientEvent("perform_audio_failed");
    showToast(t("voice.mic.toast.error"), "error");
  };
  const real: PerformVoicePorts = voice ? {
    sender: {
      start: ({ anchor, latencyMs }) => {
        sender = startPerformSender({ transport: createPerformVoiceTransport(voice), anchor0: anchor,
          calibratedLatencyMs: latencyMs, deviceId: voice.store.getState().selectedInputId, onError: failed });
      },
      stop: () => { const current = sender; sender = null; void current?.stop().catch(failed); },
    },
    receiver: {
      start: ({ anchor, itemId, performerId, report }) => {
        receiver = startPerformReceiver({ hooks: voice.encodedAudio, performerIdentity: performerId, itemId, anchor,
          audibility: createPerformAudibility(voice, performerId), sendReport: report,
          setNetEqMuted: (muted) => voice.setGainOverride(performerId, muted ? 0 : null),
          onError: () => { voice.setGainOverride(performerId, null); voice.setDucking(null); failed(); } });
      },
      stop: () => { receiver?.stop(); receiver = null; },
    },
  } : {};
  const active = transport ?? real;
  return {
    anchor: () => (playback.alignmentAvailable() ? playback.songAnchor() : null),
    sender: active.sender,
    receiver: active.receiver,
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
