import type { EncodedAudioHooks, Voice } from "@/entities/voice";

export type PerformVoiceTransport = {
  hooks: EncodedAudioHooks;
  suspendMicrophone(): { ready: Promise<unknown>; restore(): void | Promise<void> };
  publishTrack(track: MediaStreamTrack): Promise<() => Promise<void>>;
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
  };
}

export type PerformAudibility = { current(): boolean; drain?(): void; subscribe(listener: () => void): () => void };
/** Aligned PCM obeys the same personal mute, hearing set and disconnect gates as ordinary voice. */
export function createPerformAudibility(voice: Voice, identity: string, canDrain: () => boolean = () => false): PerformAudibility {
  let draining = false;
  return {
    drain: () => { draining = true; },
    current: () => {
      const state = voice.store.getState();
      return state.status === "connected" && !state.muted[identity] && state.audible.includes(identity) && (draining || canDrain() ? state.audible : state.subscribed).includes(identity);
    },
    subscribe: (listener) => voice.store.subscribe(listener),
  };
}
