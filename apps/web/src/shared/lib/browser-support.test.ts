import { describe, expect, it } from "vitest";

import { type BrowserGlobals, detectBrowserSupport } from "./browser-support";

const api = () => {};
const core = { WebSocket: api, AudioContext: api };
const voice = { RTCPeerConnection: api, navigator: { mediaDevices: { getUserMedia: api } } };
const decode = { AudioDecoder: api, AudioWorkletNode: api };
const legacy = {
  RTCRtpSender: { prototype: { createEncodedStreams: api } },
  RTCRtpReceiver: { prototype: { createEncodedStreams: api } },
};

describe("capability tiers (measured browser API shapes)", () => {
  it.each([
    ["Chromium 156", { ...core, ...voice, ...decode, ...legacy, RTCRtpScriptTransform: api }, true, true, "encoded-streams", true],
    ["Firefox 157", { ...core, ...voice, ...decode, RTCRtpScriptTransform: api }, true, true, "script-transform", false],
    ["Playwright WebKit 27.2 WPE", { ...core, ...voice, ...decode }, true, true, null, false],
    ["iOS 18.7 Safari", { ...core, ...voice, ...decode, RTCRtpScriptTransform: api }, true, true, "script-transform", false],
    ["old browser", {}, false, false, null, false],
  ] as const)("%s", (_name, globals, hasCore, hasVoice, path, canPerform) => {
    const capabilities = detectBrowserSupport(globals as BrowserGlobals);
    expect(capabilities.core.supported).toBe(hasCore);
    expect(capabilities.voice.supported).toBe(hasVoice);
    expect(capabilities.performListen.path).toBe(path);
    expect(capabilities.performListen.supported).toBe(path !== null);
    expect(capabilities.perform.supported).toBe(canPerform);
    for (const tier of Object.values(capabilities)) expect(tier.missing.length === 0).toBe(tier.supported);
  });
  it("reports missing APIs per tier and rejects non-callable values", () => {
    const capabilities = detectBrowserSupport({ ...core, ...voice, ...legacy, AudioDecoder: {}, AudioWorkletNode: api });
    expect(capabilities.core.missing).toEqual([]);
    expect(capabilities.performListen).toEqual({ supported: false, path: null, missing: ["AudioDecoder"] });
    expect(capabilities.perform.missing).toEqual(["AudioDecoder"]);
    expect(detectBrowserSupport({}).core.missing).toEqual(["WebSocket", "AudioContext"]);
    expect(detectBrowserSupport({}).voice.missing).toEqual(["RTCPeerConnection", "navigator.mediaDevices.getUserMedia"]);
  });
  it("receiver-only legacy API allows listening but never performing", () => {
    const capabilities = detectBrowserSupport({ ...decode, RTCRtpReceiver: legacy.RTCRtpReceiver });
    expect(capabilities.performListen.path).toBe("encoded-streams");
    expect(capabilities.perform.missing).toEqual(["RTCRtpSender.prototype.createEncodedStreams"]);
  });
});
