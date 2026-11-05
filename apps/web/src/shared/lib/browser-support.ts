/** Structural inputs allow jsdom/tests and stories to inject capabilities without browser globals. */
export interface BrowserGlobals {
  RTCRtpSender?: { prototype?: { createEncodedStreams?: unknown } };
  RTCRtpReceiver?: { prototype?: { createEncodedStreams?: unknown } };
  AudioDecoder?: unknown;
  AudioWorkletNode?: unknown;
}

/** Site-wide capability policy; deliberately independent of UA and feature flags. */
export function detectBrowserSupport(globals: BrowserGlobals) {
  const checks = {
    "RTCRtpSender.prototype.createEncodedStreams": globals.RTCRtpSender?.prototype?.createEncodedStreams,
    "RTCRtpReceiver.prototype.createEncodedStreams": globals.RTCRtpReceiver?.prototype?.createEncodedStreams,
    AudioDecoder: globals.AudioDecoder,
    AudioWorkletNode: globals.AudioWorkletNode,
  };
  const missing = Object.entries(checks)
    .filter(([, value]) => typeof value !== "function")
    .map(([name]) => name);
  return { supported: missing.length === 0, missing };
}
