import type { EncodedAudioHooks, Voice } from "@/entities/voice";

export type PerformVoiceTransport = {
  hooks: EncodedAudioHooks;
  suspendMicrophone(): { ready: Promise<unknown>; restore(): void | Promise<void> };
  publishTrack(track: MediaStreamTrack): Promise<() => Promise<void>>;
  /** Fresh RTP sender after a full reconnect: re-lock rather than reusing an old RTP offset. */
  onReconnect?(listener: () => void): () => void;
};
export function createPerformVoiceTransport(voice: Voice): PerformVoiceTransport {
  return {
    hooks: voice.encodedAudio,
    suspendMicrophone: () => {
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
