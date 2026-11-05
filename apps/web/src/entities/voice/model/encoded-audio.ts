import { recordClientEvent } from "@/shared/lib/telemetry";

export interface EncodedAudioHooks {
  /** Replace frames of my published track named `trackName` (identity transform when unset). */
  setSenderTransform(trackName: string, fn: ((frame: RTCEncodedAudioFrame) => void) | null): void;
  /** Observe (copy) remote frames; originals still flow to NetEq. */
  setReceiverTap(identity: string, trackName: string, fn: ((frame: RTCEncodedAudioFrame) => void) | null): void;
}

type Hook = (frame: RTCEncodedAudioFrame) => void;
/** Chromium's legacy encoded transform API, not yet included in lib.dom. */
export type EncodedAudioEndpoint = {
  createEncodedStreams(): { readable: ReadableStream<RTCEncodedAudioFrame>; writable: WritableStream<RTCEncodedAudioFrame> };
};
type Route = { identity: string | null; name: string };

/**
 * A registry belongs to the voice session, so hooks survive SDK reconnects. Streams belong to RTP endpoints.
 * Unpublishing/unsubscribing releases a route, not its pipeline: SDK receiver reuse must not call
 * createEncodedStreams a second time. Disconnect aborts the old room's pipelines without clearing hooks.
 */
export function createEncodedAudioRegistry() {
  const senders = new Map<string, Hook>();
  const receivers = new Map<string, Map<string, Hook>>();
  const installed = new WeakMap<EncodedAudioEndpoint, { route: Route | null; abort: AbortController }>();
  const active = new Set<AbortController>();
  const install = (endpoint: EncodedAudioEndpoint, route: Route) => {
    const previous = installed.get(endpoint);
    if (previous) { previous.route = route; return; }
    const abort = new AbortController();
    const entry = { route: route as Route | null, abort };
    const { readable, writable } = endpoint.createEncodedStreams();
    installed.set(endpoint, entry);
    active.add(abort);
    const transform = new TransformStream<RTCEncodedAudioFrame, RTCEncodedAudioFrame>({
      transform(frame, controller) {
        const current = entry.route;
        if (current) {
          const hook = current.identity === null ? senders.get(current.name) : receivers.get(current.identity)?.get(current.name);
          if (hook) {
            try {
              hook(current.identity === null ? frame : new (RTCEncodedAudioFrame as unknown as { new(frame: RTCEncodedAudioFrame): RTCEncodedAudioFrame })(frame));
            } catch {
              recordClientEvent("voice_encoded_hook_failed");
            }
          }
        }
        controller.enqueue(frame);
      },
    });
    void readable.pipeThrough(transform, { signal: abort.signal }).pipeTo(writable, { signal: abort.signal })
      .catch(() => { if (!abort.signal.aborted) recordClientEvent("voice_encoded_stream_failed"); })
      .finally(() => active.delete(abort));
  };
  const release = (endpoint: EncodedAudioEndpoint) => {
    const entry = installed.get(endpoint);
    if (entry) entry.route = null;
  };
  return {
    setSenderTransform(trackName: string, fn: Hook | null) {
      if (fn) senders.set(trackName, fn);
      else senders.delete(trackName);
    },
    setReceiverTap(identity: string, trackName: string, fn: Hook | null) {
      let tracks = receivers.get(identity);
      if (fn) {
        if (!tracks) { tracks = new Map(); receivers.set(identity, tracks); }
        tracks.set(trackName, fn);
      } else {
        tracks?.delete(trackName);
        if (tracks?.size === 0) receivers.delete(identity);
      }
    },
    attachSender: (endpoint: EncodedAudioEndpoint, name: string) => install(endpoint, { identity: null, name }),
    attachReceiver: (endpoint: EncodedAudioEndpoint, identity: string, name: string) => install(endpoint, { identity, name }),
    releaseSender: release,
    releaseReceiver: release,
    disconnect() {
      for (const abort of active) abort.abort();
      active.clear();
    },
    dispose() {
      this.disconnect();
      senders.clear();
      receivers.clear();
    },
  };
}
export type EncodedAudioRegistry = ReturnType<typeof createEncodedAudioRegistry>;
