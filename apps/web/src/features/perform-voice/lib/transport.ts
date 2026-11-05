import type { EncodedAudioHooks, Voice } from "@/entities/voice";

export type PerformVoiceTransport = {
  hooks: EncodedAudioHooks;
  suspendMicrophone(): { ready: Promise<unknown>; restore(): void | Promise<void> };
  publishTrack(track: MediaStreamTrack): Promise<() => Promise<void>>;
  /** Fresh RTP sender after a full reconnect: re-lock rather than reusing an old RTP offset. */
  onReconnect?(listener: () => void): () => void;
};
/** Structural bridge until F9's lease types land on the shared base; no arbitration lives here. */
type LeaseVoice = Voice & {
  acquireMicLease?(owner: "perform", mode: "suspend"): Promise<{
    result: "on" | "denied" | "unavailable" | "error";
    release(): Promise<void>;
  }>;
};
export function createPerformVoiceTransport(voice: LeaseVoice): PerformVoiceTransport {
  return {
    hooks: voice.encodedAudio,
    suspendMicrophone: () => {
      if (!voice.acquireMicLease) return voice.suspendMicrophoneForPerform();
      const lease = voice.acquireMicLease("perform", "suspend");
      return {
        ready: lease.then((value) => {
          if (value.result !== "on") throw new Error(`PRF-microphone: ${value.result}`);
        }),
        restore: async () => { await (await lease).release(); },
      };
    },
    publishTrack: (track) => voice.publishPerformTrack(track),
    onReconnect: (listener) => voice.store.subscribe((next, prev) => {
      if (next.status === "connected" && prev.status !== "connected") listener();
    }),
  };
}

export type PerformAudibility = { current(): boolean; subscribe(listener: () => void): () => void };
/** Aligned PCM obeys the same personal mute, hearing set and disconnect gates as ordinary voice. */
export function createPerformAudibility(voice: Voice, identity: string): PerformAudibility {
  return {
    current: () => {
      const state = voice.store.getState();
      return state.status === "connected" && !state.muted[identity] && state.subscribed.includes(identity);
    },
    subscribe: (listener) => voice.store.subscribe(listener),
  };
}
