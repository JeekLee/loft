import { vi } from "vitest";

/** Explicit Chromium API surface for tests with fake media ports (jsdom/Node have no WebRTC). */
export function stubChromiumCapabilities() {
  vi.stubGlobal("RTCPeerConnection", function () {});
  vi.stubGlobal("navigator", { mediaDevices: { getUserMedia() {}, addEventListener() {}, removeEventListener() {}, enumerateDevices: async () => [] } });
  vi.stubGlobal("RTCRtpSender", { prototype: { createEncodedStreams() {} } });
  vi.stubGlobal("RTCRtpReceiver", { prototype: { createEncodedStreams() {} } });
  vi.stubGlobal("AudioDecoder", function () {});
  vi.stubGlobal("AudioWorkletNode", function () {});
}
