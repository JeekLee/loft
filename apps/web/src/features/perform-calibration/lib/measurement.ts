import { openMicrophoneStream } from "@/entities/voice";
import { IS_PRODUCTION_BUILD, clientEnv } from "@/shared/config/client-env";
import { sharedAudio, type SharedAudio } from "@/shared/lib/audio";

import { chirp, detectLatency } from "../model/dsp";
import { estimateLatency, type CalibrationDevices } from "../model/storage";
import recorderUrl from "./recorder-worklet.js?url";

type AudioWithSink = AudioContext & { sinkId?: string | object };
type DebugWindow = { __loftCalibration?: { loopbackDelayMs: number | null } };

/** Hook state contains only a delay; the actual graph still traverses the recorder and DSP. */
export function installCalibrationDebugHook(): () => void {
  if (IS_PRODUCTION_BUILD || !clientEnv.features.perform) return () => {};
  const target = globalThis as DebugWindow;
  const hook = { loopbackDelayMs: null as number | null };
  target.__loftCalibration = hook;
  return () => { if (target.__loftCalibration === hook) delete target.__loftCalibration; };
}

export function currentCalibrationDevices(inputDeviceId: string | null): CalibrationDevices {
  // The app currently has no output picker. The shared context uses the system default sink.
  return { inputDeviceId, outputDeviceId: "default" };
}

export type CalibrationMeasurement = { measure(signal: AbortSignal): Promise<number | null>; estimate(): number; dispose(): void };
const loadedRecorders = new WeakMap<AudioContext, Promise<void>>();

/** Lazy resources: constructing a session does not create audio or request mic permission. */
export function createCalibrationMeasurement(devices: CalibrationDevices, audio: SharedAudio = sharedAudio): CalibrationMeasurement {
  let stream: MediaStream | null = null;
  let input: AudioNode | null = null;
  let recorder: AudioWorkletNode | null = null;
  let mute: GainNode | null = null;
  let keepalive: ConstantSourceNode | null = null;
  let output: GainNode | null = null;
  let clicks: AudioBufferSourceNode[] = [];
  let inputLatency = 0;
  let disposed = false;
  const dispose = () => {
    disposed = true;
    for (const click of clicks) { try { click.stop(); } catch { /* Already ended. */ } click.disconnect(); }
    clicks = [];
    input?.disconnect();
    recorder?.disconnect();
    if (recorder) {
      recorder.port.postMessage({ type: "stop" });
      recorder.port.onmessage = null;
      recorder.port.close();
    }
    mute?.disconnect();
    keepalive?.stop();
    keepalive?.disconnect();
    output?.disconnect();
    for (const track of stream?.getTracks() ?? []) track.stop();
    stream = null;
    recorder = null;
    keepalive = null;
  };
  return {
    estimate: () => estimateLatency(audio.context(), inputLatency),
    dispose,
    async measure(signal) {
      const check = () => {
        if (disposed || signal.aborted) throw new DOMException("Calibration cancelled", "AbortError");
      };
      check();
      const ctx = audio.context() as AudioWithSink;
      // A requested device pair must describe the actual shared context's sink.
      const sinkId = typeof ctx.sinkId === "string" && ctx.sinkId ? ctx.sinkId : "default";
      if ((devices.outputDeviceId || "default") !== sinkId) throw new Error("Output device changed");
      const abort = () => dispose();
      signal.addEventListener("abort", abort, { once: true });
      try {
        await audio.resume();
        check();
        let delay: number | null = null;
        if (!IS_PRODUCTION_BUILD) delay = (globalThis as DebugWindow).__loftCalibration?.loopbackDelayMs ?? null;
        if (delay !== null && (!Number.isFinite(delay) || delay < 0 || delay > 2000)) delay = null;
        if (delay !== null) {
          const loopback = ctx.createDelay(3);
          loopback.delayTime.value = delay / 1000;
          input = loopback;
        } else {
          stream = await openMicrophoneStream({
            ...(devices.inputDeviceId && devices.inputDeviceId !== "default" ? { deviceId: { exact: devices.inputDeviceId } } : {}),
            echoCancellation: false, noiseSuppression: false, autoGainControl: false,
          });
          check();
          const settings = stream.getAudioTracks()[0]?.getSettings() as (MediaTrackSettings & { latency?: number }) | undefined;
          inputLatency = settings?.latency ?? 0;
          input = ctx.createMediaStreamSource(stream);
        }
        let loaded = loadedRecorders.get(ctx);
        if (!loaded) {
          loaded = ctx.audioWorklet.addModule(recorderUrl).catch((error: unknown) => {
            loadedRecorders.delete(ctx);
            throw error;
          });
          loadedRecorders.set(ctx, loaded);
        }
        await loaded;
        check();
        recorder = new AudioWorkletNode(ctx, "loft-calibration-recorder");
        mute = ctx.createGain();
        mute.gain.value = 0;
        input.connect(recorder).connect(mute).connect(audio.master());
        // Keep the device clock alive while recording silence (KI-016).
        keepalive = ctx.createConstantSource();
        keepalive.offset.value = 1e-6;
        keepalive.connect(audio.master());
        keepalive.start();
        output = ctx.createGain();
        output.gain.value = 0.25;
        output.connect(audio.master());
        if (delay !== null) output.connect(input);
        const rate = ctx.sampleRate;
        const start = Math.ceil((ctx.currentTime + 0.15) * rate);
        const end = start + Math.round(5.55 * rate);
        const captured = new Float32Array(end - start);
        const result = new Promise<number | null>((resolve, reject) => {
          const onAbort = () => reject(new DOMException("Calibration cancelled", "AbortError"));
          signal.addEventListener("abort", onAbort, { once: true });
          // Time out if a device disappears or its context stops producing frames.
          const timeout = globalThis.setTimeout(() => { finish(); reject(new Error("Calibration timed out")); }, 10_000);
          const finish = () => { globalThis.clearTimeout(timeout); signal.removeEventListener("abort", onAbort); };
          recorder!.port.onmessage = (event: MessageEvent<{ frame: number; samples: Float32Array }>) => {
            const { frame, samples } = event.data;
            const from = Math.max(start, frame);
            const to = Math.min(end, frame + samples.length);
            if (to > from) captured.set(samples.subarray(from - frame, to - frame), from - start);
            if (frame + samples.length >= end) { finish(); resolve(detectLatency(captured, rate)); }
          };
          // Reject immediately and clear the watchdog on cancellation.
          signal.addEventListener("abort", finish, { once: true });
        });
        for (let i = 0; i < 8; i++) {
          const pulse = chirp(rate, i);
          const buffer = ctx.createBuffer(1, pulse.length, rate);
          buffer.copyToChannel(pulse, 0);
          const click = ctx.createBufferSource();
          click.buffer = buffer;
          click.connect(output);
          click.start(start / rate + i * 0.5);
          clicks.push(click);
        }
        return await result;
      } finally {
        signal.removeEventListener("abort", abort);
        dispose();
      }
    },
  };
}
