import { describe, expect, it } from "vitest";

import { type BrowserGlobals, detectBrowserSupport } from "./browser-support";

const supported = (): BrowserGlobals => ({
  RTCRtpSender: { prototype: { createEncodedStreams() {} } },
  RTCRtpReceiver: { prototype: { createEncodedStreams() {} } },
  AudioDecoder() {},
  AudioWorkletNode() {},
});

describe("browser support", () => {
  it("accepts all four capabilities without consulting a user agent", () => {
    expect(detectBrowserSupport(supported())).toEqual({ supported: true, missing: [] });
  });
  it.each([
    ["RTCRtpSender", "RTCRtpSender.prototype.createEncodedStreams"],
    ["RTCRtpReceiver", "RTCRtpReceiver.prototype.createEncodedStreams"],
    ["AudioDecoder", "AudioDecoder"],
    ["AudioWorkletNode", "AudioWorkletNode"],
  ] as const)("rejects a missing %s", (key, name) => {
    expect(detectBrowserSupport({ ...supported(), [key]: undefined })).toEqual({ supported: false, missing: [name] });
  });
  it.each(["RTCRtpSender", "RTCRtpReceiver"] as const)("rejects %s without its encoded stream method", (key) => {
    expect(detectBrowserSupport({ ...supported(), [key]: { prototype: {} } })).toEqual({
      supported: false,
      missing: [`${key}.prototype.createEncodedStreams`],
    });
  });
  it("rejects absent prototype methods and non-callable APIs", () => {
    expect(detectBrowserSupport({ RTCRtpSender: { prototype: {} }, AudioDecoder: {} }).missing).toHaveLength(4);
  });
  it("handles an environment without browser APIs", () => {
    expect(detectBrowserSupport({}).missing).toHaveLength(4);
  });
});
