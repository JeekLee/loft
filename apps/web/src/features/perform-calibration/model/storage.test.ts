import { describe, expect, it } from "vitest";
import { createCalibrationStorage, estimateLatency, latencyKey } from "./storage";

describe("device calibration storage", () => {
  it("keys both devices and retains the estimate marker and timestamp", () => {
    const map = new Map<string, string>();
    const store = createCalibrationStorage({ getItem: (k) => map.get(k) ?? null, setItem: (k, v) => { map.set(k, v); } });
    const devices = { inputDeviceId: "usb", outputDeviceId: "headphones" };
    expect(latencyKey(devices)).toBe("loft.perform.latency.v1:usb|headphones");
    expect(latencyKey({})).toBe("loft.perform.latency.v1:default|default");
    const result = { latencyMs: 123, measuredAt: 42, method: "estimate" as const };
    expect(store.set(devices, result)).toBe(true);
    expect(store.get(devices)).toEqual(result);
    expect(store.get({ ...devices, inputDeviceId: "other" })).toBeNull();
    expect(store.get({ ...devices, outputDeviceId: "other" })).toBeNull();
  });
  it("handles corrupt and blocked storage", () => {
    const store = createCalibrationStorage({ getItem: () => '{"latencyMs":-1}', setItem: () => { throw Error(); } });
    expect(store.get({})).toBeNull();
    expect(store.set({}, { latencyMs: 1, method: "loopback", measuredAt: 1 })).toBe(false);
    expect(createCalibrationStorage({ getItem: () => { throw Error(); }, setItem: () => {} }).get({})).toBeNull();
  });
  it("sums browser output and microphone latency, absent values count as zero", () => {
    expect(estimateLatency({ baseLatency: 0.01, outputLatency: 0.02 }, 0.007)).toBe(37);
    expect(estimateLatency({})).toBe(0);
  });
  it("leaves the output latency out (unread) where reading it can hang the tab (KI-066)", () => {
    const ctx = { baseLatency: 0.01, get outputLatency(): number { throw new Error("read outputLatency"); } };
    expect(estimateLatency(ctx, 0.007, false)).toBe(17);
  });
});
