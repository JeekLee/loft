import type { PerformCalibration } from "@/entities/perform";
import type { PlaybackSession } from "@/entities/playback";
import type { Voice } from "@/entities/voice";
import { createPerformAudibility, createPerformVoiceTransport, startPerformSender, startPerformReceiver } from "@/features/perform-voice";
import { currentCalibrationDevices, getCalibratedLatency, openCalibration } from "@/features/perform-calibration";

import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";
import { t } from "@/shared/lib/i18n";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { showToast } from "@/shared/ui/toast";

import type { PerformAudioPorts } from "./perform-binding";
import { performTestInput } from "./perform-test-hooks";

/** Browser composition uses the real transport; tests may replace these lifecycle ports. */
export type PerformVoicePorts = Pick<PerformAudioPorts, "sender" | "receiver">;
export function createBrowserPerformAudio(
  playback: PlaybackSession,
  voice: Voice | null,
  transport?: PerformVoicePorts,
): PerformAudioPorts {
  let sender: ReturnType<typeof startPerformSender> | null = null;
  let receiver: ReturnType<typeof startPerformReceiver> | null = null;
  const listeners = new Set<() => void>();
  let offVoice: (() => void) | undefined;
  let connection = 0, failedConnection: number | null = null, generation = 0, stopping = 0;
  const notify = () => { for (const listener of listeners) listener(); };
  const feedback = () => {
    recordClientEvent("perform_audio_failed");
    showToast(t("voice.mic.toast.error"), "error");
  };
  const failureFor = (run: number) => {
    const epoch = connection;
    let reported = false;
    return () => {
      if (!reported) { reported = true; feedback(); }
      if (generation !== run || epoch !== connection) return;
      failedConnection = connection;
      notify(); // null anchor clears the binding's running key without a retry loop
    };
  };
  const real: PerformVoicePorts = voice ? {
    sender: {
      start: ({ anchor, latencyMs }) => {
        const failed = failureFor(++generation);
        sender = startPerformSender({ transport: createPerformVoiceTransport(voice), anchor0: anchor,
          calibratedLatencyMs: latencyMs, deviceId: voice.store.getState().selectedInputId, onError: failed,
          ...(!IS_PRODUCTION_BUILD ? performTestInput() : undefined) });
      },
      stop: () => {
        generation++; const current = sender; sender = null;
        if (!current) return;
        stopping++;
        void current.stop().catch(feedback).finally(() => { stopping--; notify(); });
      },
    },
    receiver: {
      start: ({ anchor, itemId, performerId, report }) => {
        const run = ++generation, failed = failureFor(run);
        receiver = startPerformReceiver({ hooks: voice.encodedAudio, performerIdentity: performerId, itemId, anchor,
          audibility: createPerformAudibility(voice, performerId), sendReport: report,
          setNetEqMuted: (muted) => voice.setGainOverride(performerId, muted ? 0 : null),
          onError: () => {
            if (generation === run) { voice.setGainOverride(performerId, null); voice.setDucking(null); }
            failed();
          } });
      },
      stop: () => { generation++; receiver?.stop(); receiver = null; },
    },
  } : {};
  const active = transport ?? real;
  return {
    anchor: () => (voice?.store.getState().status === "connected" && stopping === 0 && failedConnection !== connection && playback.alignmentAvailable() ? playback.songAnchor() : null),
    onChange: (listener) => {
      listeners.add(listener);
      offVoice ??= voice?.store.subscribe((next, previous) => {
        if (next.status === previous.status) return;
        connection++; failedConnection = null; notify();
      });
      return () => {
        listeners.delete(listener);
        if (!listeners.size) { offVoice?.(); offVoice = undefined; }
      };
    },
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
