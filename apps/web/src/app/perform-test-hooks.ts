import type { PlaybackSession } from "@/entities/playback";
import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";
import { sharedAudio } from "@/shared/lib/audio";

/** Installed by the dev composition only. Synthetic input is at the captured-mic context boundary:
 * it excludes acoustic input/output latency while exercising encoder, SFU, stamps, decoder and ring.
 */
type Chunk = { frame: number; renderFrame: number; sequence: number; pcm: Float32Array };
export type PerformTestHook = {
  enableSinger(endingToneMs?: number): void;
  input(): { openMicrophone(): Promise<MediaStream>; createInput(): AudioNode } | undefined;
  anchorTime(songMs: number): number | null;
  startRecording(): Promise<void>;
  recording(): { chunks: Chunk[]; rate: number; gaps: number };
  stopRecording(): void;
};
type TestWindow = { __loftPerformTest?: PerformTestHook };
export function installPerformTestHooks(playback: PlaybackSession) {
  if (IS_PRODUCTION_BUILD) return () => {};
  const w = window as unknown as TestWindow;
  let singer = false, endingToneMs: number | undefined;
  const inputs = new Set<() => void>();
  let capture: AudioWorkletNode | undefined, silent: GainNode | undefined;
  let chunks: Chunk[] = [], gaps = 0, nextFrame: number | undefined, nextSequence = 0;
  const hook: PerformTestHook = {
    enableSinger: (ending) => { singer = true; endingToneMs = ending; },
    input: () => {
      if (!singer) return undefined;
      let timer: ReturnType<typeof setInterval> | undefined, input: GainNode | undefined;
      const sources = new Set<AudioBufferSourceNode>();
      const dispose = () => {
        if (timer !== undefined) clearInterval(timer);
        for (const source of sources) { source.stop(); source.disconnect(); }
        sources.clear(); input?.disconnect(); inputs.delete(dispose);
      };
      inputs.add(dispose);
      return {
      openMicrophone: async () => {
        const unused = sharedAudio.context().createMediaStreamDestination();
        for (const track of unused.stream.getTracks()) {
          const stop = track.stop.bind(track);
          track.stop = () => { dispose(); stop(); };
        }
        return unused.stream;
      },
      createInput: () => {
        const ctx = sharedAudio.context();
        input = ctx.createGain();
        let item: string | null = null, scheduled = -1, endingScheduled = false;
        const tone = (at: number, frequency: number) => {
          const buffer = ctx.createBuffer(1, 1440, 48000), pcm = buffer.getChannelData(0);
          for (let i = 0; i < pcm.length; i++) pcm[i] = 0.3 * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / 1439)) * Math.sin(2 * Math.PI * frequency * i / 48000);
          const source = ctx.createBufferSource(); source.buffer = buffer; source.connect(input!);
          sources.add(source); source.onended = () => { sources.delete(source); source.disconnect(); };
          source.start(at);
        };
        const schedule = () => {
          const anchor = playback.songAnchor(), state = playback.store.getState().state?.nowPlaying;
          if (!anchor || !state) return;
          if (item !== state.item.itemId) { item = state.item.itemId; scheduled = -1; endingScheduled = false; }
          // Only future beats, using the performer's actual mutable F5 accompaniment anchor.
          for (let beat = Math.max(scheduled + 1, 0); beat < state.item.durationMs / 500 - 1; beat++) {
            const at = anchor.ctxTimeAt(500 + beat * 500);
            if (at > ctx.currentTime + 0.25) break;
            scheduled = beat;
            if (at < ctx.currentTime + 0.025) continue;
            tone(at, 2000 + beat % 8 * 300);
          }
          if (endingToneMs !== undefined && !endingScheduled) {
            const at = anchor.ctxTimeAt(endingToneMs);
            if (at <= ctx.currentTime + 0.25 && at >= ctx.currentTime + 0.025) {
              endingScheduled = true; tone(at, 3200);
            }
          }
        };
        if (timer !== undefined) clearInterval(timer);
        timer = setInterval(schedule, 25); schedule();
        return input;
      },
      };
    },
    anchorTime: (ms) => playback.songAnchor()?.ctxTimeAt(ms) ?? null,
    async startRecording() {
      hook.stopRecording(); chunks = []; gaps = 0; nextFrame = undefined; nextSequence = 0;
      const ctx = sharedAudio.context(); await sharedAudio.resume();
      const source = PERFORM_CAPTURE_PROCESSOR;
      const url = URL.createObjectURL(new Blob([source], { type: "text/javascript" }));
      // Each context registers this processor just once; subsequent recordings reuse it.
      if (!registered.has(ctx)) {
        try { await ctx.audioWorklet.addModule(url); registered.add(ctx); } finally { URL.revokeObjectURL(url); }
      } else URL.revokeObjectURL(url);
      capture = new AudioWorkletNode(ctx, "loft-perform-capture"); silent = ctx.createGain(); silent.gain.value = 0;
      sharedAudio.master().connect(capture); capture.connect(silent); silent.connect(ctx.destination);
      capture.port.onmessage = (event: MessageEvent<Chunk>) => {
        if ((nextFrame !== undefined && event.data.frame !== nextFrame) || event.data.sequence !== nextSequence) gaps++;
        nextSequence = event.data.sequence + 1;
        nextFrame = event.data.frame + event.data.pcm.length;
        chunks.push(event.data);
      };
    },
    recording: () => ({ chunks, rate: sharedAudio.context().sampleRate, gaps }),
    stopRecording() {
      if (capture) { sharedAudio.master().disconnect(capture); capture.port.postMessage({ type: "stop" }); capture.port.onmessage = null; capture.port.close(); capture.disconnect(); capture = undefined; }
      silent?.disconnect(); silent = undefined;
    },
  };
  w.__loftPerformTest = hook;
  return () => {
    hook.stopRecording();
    for (const dispose of inputs) dispose();
    if (w.__loftPerformTest === hook) delete w.__loftPerformTest;
  };
}
const registered = new WeakSet<AudioContext>();
/** Call only from the dev-only sender adapter. No production capture override. */
export const performTestInput = () => IS_PRODUCTION_BUILD ? undefined : (globalThis as TestWindow).__loftPerformTest?.input();

export const PERFORM_CAPTURE_PROCESSOR = `class Capture extends AudioWorkletProcessor {
  constructor() { super(); this.stopped=false; this.sequence=0; this.sampleIndex=null; this.port.onmessage=({data})=>{if(data.type==="stop")this.stopped=true;}; }
  process(inputs,outputs) { if(this.stopped)return false; const pcm=inputs[0]?.[0]??new Float32Array(outputs?.[0]?.[0]?.length??128); this.sampleIndex??=currentFrame; this.port.postMessage({frame:this.sampleIndex,renderFrame:currentFrame,sequence:this.sequence++,pcm:pcm.slice()}); this.sampleIndex+=pcm.length; return true; }
} registerProcessor('loft-perform-capture',Capture);`;
