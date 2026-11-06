/** Structural inputs keep capability policy injectable, without consulting the user agent. */
export interface BrowserGlobals {
  WebSocket?: unknown;
  AudioContext?: unknown;
  RTCPeerConnection?: unknown;
  navigator?: { mediaDevices?: { getUserMedia?: unknown } };
  RTCRtpSender?: { prototype?: object };
  RTCRtpReceiver?: { prototype?: object };
  RTCRtpScriptTransform?: unknown;
  AudioDecoder?: unknown;
  AudioWorkletNode?: unknown;
}

export type PerformListenPath = "encoded-streams" | "script-transform" | null;
// Enable once the standard receiver is attached and its fallback is ready (M13 I2).
const STANDARD_RECEIVER_ENABLED = false;
const callable = (value: unknown) => typeof value === "function";
const tier = (checks: Record<string, unknown>) => {
  const missing = Object.entries(checks).filter(([, value]) => !callable(value)).map(([name]) => name);
  return { supported: missing.length === 0, missing };
};

/** Only core blocks login. Codec support and runtime failures remain the audio adapters' responsibility. */
export function detectBrowserSupport(globals: BrowserGlobals) {
  const sender = (globals.RTCRtpSender?.prototype as { createEncodedStreams?: unknown } | undefined)?.createEncodedStreams;
  const receiver = (globals.RTCRtpReceiver?.prototype as { createEncodedStreams?: unknown } | undefined)?.createEncodedStreams;
  const candidate: PerformListenPath = callable(receiver) ? "encoded-streams"
    : callable(globals.RTCRtpScriptTransform) ? "script-transform" : null;
  const decode = { AudioDecoder: globals.AudioDecoder, AudioWorkletNode: globals.AudioWorkletNode };
  const listen = tier({
    "RTCRtpReceiver.prototype.createEncodedStreams OR RTCRtpScriptTransform": callable(receiver) ? receiver : STANDARD_RECEIVER_ENABLED ? globals.RTCRtpScriptTransform : undefined,
    ...decode,
  });
  return {
    core: tier({ WebSocket: globals.WebSocket, AudioContext: globals.AudioContext }),
    voice: tier({ RTCPeerConnection: globals.RTCPeerConnection, "navigator.mediaDevices.getUserMedia": globals.navigator?.mediaDevices?.getUserMedia }),
    performListen: { ...listen, path: listen.supported ? candidate : null },
    // The existing touch-primary rule is combined with this API tier at performing entry points.
    perform: {
      encodedStreams: callable(sender) && callable(receiver),
      ...tier({
        "RTCRtpSender.prototype.createEncodedStreams": sender,
        "RTCRtpReceiver.prototype.createEncodedStreams": receiver,
        ...decode,
      }),
    },
  };
}
