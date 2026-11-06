import { recordClientEvent } from "@/shared/lib/telemetry";

import { receiverPath } from "./receiver-path";

export interface EncodedAudioHooks {
  /** Replace frames of my published track named `trackName` (identity transform when unset). */
  setSenderTransform(trackName: string, fn: ((frame: RTCEncodedAudioFrame) => void) | null): void;
  /** Observe (copy) remote frames; originals still flow to NetEq. */
  setReceiverTap(identity: string, trackName: string, fn: ((frame: RTCEncodedAudioFrame) => void) | null, onError?: () => void): void;
}

type Hook = (frame: RTCEncodedAudioFrame) => void;
/** Chromium's legacy encoded transform API, not yet included in lib.dom. */
export type EncodedAudioEndpoint = {
  createEncodedStreams?(): { readable: ReadableStream<RTCEncodedAudioFrame>; writable: WritableStream<RTCEncodedAudioFrame> };
  transform?: unknown;
};
type Route = { identity: string | null; name: string };

/** Session-scoped hook configuration; each adapter owns a separate room pipeline scope. */
export function createEncodedAudioRegistry() {
  const senders = new Map<string, Hook>();
  const receivers = new Map<string, Map<string, Hook>>();
  const failures = new Map<string, Map<string, () => void>>();
  const unavailable = new Map<string, Map<string, number>>();
  let latestScope = 0;
  const rooms = new Set<() => void>();

  const createScope = () => {
    const scope = ++latestScope;
    type Entry = { endpoint: EncodedAudioEndpoint; route: Route | null; abort: AbortController };
    type ScriptEntry = { endpoint: EncodedAudioEndpoint; route: Route | null; generation: number; worker: Worker; port: MessagePort };
    const scripts = new Map<EncodedAudioEndpoint, ScriptEntry>();
    const retired = new WeakSet<EncodedAudioEndpoint>();
    const generationEndpoints = new Set<EncodedAudioEndpoint>();
    const notifyFailure = (route: Route | null) => {
      recordClientEvent("voice_encoded_stream_failed");
      if (route?.identity && scope === latestScope) {
        let names = unavailable.get(route.identity);
        if (!names) { names = new Map(); unavailable.set(route.identity, names); }
        names.set(route.name, scope);
        failures.get(route.identity)?.get(route.name)?.();
      }
    };
    const earlyFailures = new WeakSet<EncodedAudioEndpoint>();
    const installScript = (endpoint: EncodedAudioEndpoint, route: Route | null) => {
      if (retired.has(endpoint)) return;
      generationEndpoints.add(endpoint);
      if (route && earlyFailures.has(endpoint)) { notifyFailure(route); return; }
      const previous = scripts.get(endpoint);
      if (previous) {
        if (!route) return;
        previous.route = route;
        previous.port.postMessage({ type: "route", generation: ++previous.generation, enabled: route.name === "perform" });
        return;
      }
      let worker: Worker | undefined;
      let channel: MessageChannel | undefined;
      try {
        worker = new Worker(new URL("./receiver-transform.worker.js", import.meta.url), { type: "module" });
        channel = new MessageChannel();
        const entry: ScriptEntry = { endpoint, route, generation: 0, worker, port: channel.port1 };
        const fail = () => {
          if (scripts.get(endpoint) !== entry) return;
          const current = entry.route; entry.route = null;
          if (!current) earlyFailures.add(endpoint);
          // Detaching restores the browser's ordinary voice pipeline, including when the worker crashed.
          endpoint.transform = null;
          entry.port.close(); entry.worker.terminate(); scripts.delete(endpoint);
          notifyFailure(current);
        };
        entry.port.onmessage = ({ data }: MessageEvent<{ type: string; generation: number; data: ArrayBuffer; timestamp: number; metadata: RTCEncodedAudioFrameMetadata }>) => {
          if (data.type === "error") { fail(); return; }
          const current = entry.route;
          if (data.type !== "frame" || data.generation !== entry.generation || !current?.identity) return;
          const hook = receivers.get(current.identity)?.get(current.name);
          try {
            hook?.({ data: data.data, timestamp: data.timestamp, getMetadata: () => data.metadata } as RTCEncodedAudioFrame);
          } catch { recordClientEvent("voice_encoded_hook_failed"); }
        };
        worker.onerror = fail;
        worker.onmessageerror = fail;
        entry.port.onmessageerror = fail;
        scripts.set(endpoint, entry);
        rooms.add(disconnect);
        const api = globalThis as unknown as { RTCRtpScriptTransform: new (worker: Worker, options: object, transfer: Transferable[]) => unknown };
        endpoint.transform = new api.RTCRtpScriptTransform(worker, { port: channel.port2, enabled: route?.name === "perform" }, [channel.port2]);
        if (scope === latestScope && route) unavailable.get(route.identity!)?.delete(route.name);
      } catch {
        worker?.terminate(); channel?.port1.close(); channel?.port2.close(); scripts.delete(endpoint);
        if (!route) earlyFailures.add(endpoint);
        notifyFailure(route);
      }
    };
    const installed = new WeakMap<EncodedAudioEndpoint, Entry>();
    const active = new Set<Entry>();
    const retireReceivers = () => {
      for (const endpoint of generationEndpoints) retired.add(endpoint);
      generationEndpoints.clear();
      for (const entry of scripts.values()) {
        entry.route = null; entry.endpoint.transform = null;
        entry.port.close(); entry.worker.terminate();
      }
      scripts.clear();
      for (const [identity, names] of unavailable) {
        for (const [name, owner] of names) if (owner === scope) names.delete(name);
        if (names.size === 0) unavailable.delete(identity);
      }
    };
    const disconnect = () => {
      retireReceivers();
      for (const entry of active) {
        entry.route = null;
        installed.delete(entry.endpoint);
        entry.abort.abort();
      }
      active.clear();
      rooms.delete(disconnect);
    };
    const install = (endpoint: EncodedAudioEndpoint, route: Route) => {
      if (route.identity !== null && (!endpoint.createEncodedStreams || receiverPath() === "script-transform")) {
        if (receiverPath() === "script-transform") {
          if (route.name === "perform") installScript(endpoint, route);
          else release(endpoint);
        }
        return;
      }
      if (!endpoint.createEncodedStreams) return;
      const previous = installed.get(endpoint);
      if (previous && !previous.abort.signal.aborted) { previous.route = route; return; }
      const abort = new AbortController();
      const entry: Entry = { endpoint, route, abort };
      const { readable, writable } = endpoint.createEncodedStreams();
      installed.set(endpoint, entry);
      active.add(entry);
      rooms.add(disconnect);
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
        .finally(() => {
          active.delete(entry);
          if (active.size === 0 && scripts.size === 0) rooms.delete(disconnect);
        });
    };
    const release = (endpoint: EncodedAudioEndpoint) => {
      const script = scripts.get(endpoint);
      if (script) {
        script.route = null;
        script.port.postMessage({ type: "route", generation: ++script.generation, enabled: false });
      }
      const entry = installed.get(endpoint);
      if (entry) entry.route = null;
    };
    return {
      // Install while handling native track, before the SDK waits for media/unmute.
      // Until routing resolves, even prospective ordinary tracks are pass-through.
      retireReceivers,
      prepareReceiver: (endpoint: EncodedAudioEndpoint) => {
        if (receiverPath() === "script-transform") installScript(endpoint, null);
      },
      attachSender: (endpoint: EncodedAudioEndpoint, name: string) => install(endpoint, { identity: null, name }),
      attachReceiver: (endpoint: EncodedAudioEndpoint, identity: string, name: string) => install(endpoint, { identity, name }),
      // Keep pass-through alive on unsubscribe: an SDK endpoint can be reused without recreating its stream.
      releaseSender: release,
      releaseReceiver: release,
      disconnect,
    };
  };

  return {
    setSenderTransform(trackName: string, fn: Hook | null) {
      if (fn) senders.set(trackName, fn);
      else senders.delete(trackName);
    },
    setReceiverTap(identity: string, trackName: string, fn: Hook | null, onError?: () => void) {
      let errors = failures.get(identity);
      if (fn && onError) {
        if (!errors) { errors = new Map(); failures.set(identity, errors); }
        errors.set(trackName, onError);
        if (unavailable.get(identity)?.get(trackName) === latestScope) queueMicrotask(() => {
          if (unavailable.get(identity)?.get(trackName) === latestScope && failures.get(identity)?.get(trackName) === onError) onError();
        });
      } else {
        errors?.delete(trackName);
        if (errors?.size === 0) failures.delete(identity);
      }
      let tracks = receivers.get(identity);
      if (fn) {
        if (!tracks) { tracks = new Map(); receivers.set(identity, tracks); }
        tracks.set(trackName, fn);
      } else {
        tracks?.delete(trackName);
        if (tracks?.size === 0) receivers.delete(identity);
      }
    },
    createScope,
    dispose() {
      for (const disconnect of rooms) disconnect();
      senders.clear();
      receivers.clear();
      failures.clear();
      unavailable.clear();
    },
  };
}
export type EncodedAudioRegistry = ReturnType<typeof createEncodedAudioRegistry>;
