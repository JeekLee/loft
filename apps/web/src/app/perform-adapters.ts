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
  const mutes = new Map<string, Set<symbol>>();
  let offVoice: (() => void) | undefined;
  let connection = 0, failedConnection: number | null = null, generation = 0, stopping = 0;
  const notify = () => { for (const listener of listeners) listener(); };
  const feedback = () => {
    recordClientEvent("perform_audio_failed");
    showToast(t("voice.mic.toast.error"), "error");
  };
  const failureFor = (run: number, listenerFailure?: () => void) => {
    const epoch = connection;
    let reported = false;
    return () => {
      if (generation !== run || epoch !== connection) return;
      if (!reported) { reported = true; if (listenerFailure) listenerFailure(); else feedback(); }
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
      start: ({ anchor, itemId, performerId, report, onAlignment }) => {
        const run = ++generation, failed = failureFor(run, () => onAlignment?.("fallback"));
        const state = playback.store.getState();
        const np = [state.state?.nowPlaying, state.presentedNowPlaying].find((item) => item?.item.itemId === itemId);
        const owner = Symbol(itemId);
        const setMuted = (muted: boolean) => {
          const owners = mutes.get(performerId) ?? new Set<symbol>();
          if (muted) owners.add(owner); else owners.delete(owner);
          mutes.set(performerId, owners);
          voice.setGainOverride(performerId, owners.size ? 0 : null);
        };
        const current = startPerformReceiver({ hooks: voice.encodedAudio, performerIdentity: performerId, itemId, anchor,
          audibility: createPerformAudibility(voice, performerId, () => !!np && playback.naturalTailRemaining?.(np) != null), sendReport: report,
          setNetEqMuted: setMuted,
          onAlignment: (status) => { if (generation === run) onAlignment?.(status); },
          onError: () => {
            if (generation === run) { setMuted(false); voice.setDucking(null); }
            failed();
          } });
        receiver = current;
        return {
          drain: () => current.drain(),
          stop: () => { current.stop(); if (receiver === current) receiver = null; },
        };
      },
      stop: () => { generation++; receiver?.stop(); receiver = null; },
    },
  } : {};
  const active = transport ?? real;
  return {
    anchor: (np) => {
      const state = playback.store.getState();
      const belongs = [state.presentedNowPlaying, state.state?.nowPlaying].some((item) =>
        item?.item.itemId === np?.item.itemId && item?.startedAtServerMs === np?.startedAtServerMs);
      return belongs && voice?.store.getState().status === "connected" && stopping === 0 && failedConnection !== connection && playback.alignmentAvailable()
        ? playback.songAnchor(np) : null;
    },
    listenerAudible: (identity) => voice ? createPerformAudibility(voice, identity).current() : false,
    onChange: (listener) => {
      listeners.add(listener);
      offVoice ??= voice?.store.subscribe((next, previous) => {
        if (next.status === previous.status) {
          if (next.subscribed !== previous.subscribed || next.audible !== previous.audible || next.muted !== previous.muted) notify();
          return;
        }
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
