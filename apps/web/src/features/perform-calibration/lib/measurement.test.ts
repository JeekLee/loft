import { afterEach, describe, expect, it, vi } from "vitest";
import type { SharedAudio } from "@/shared/lib/audio";
import { createCalibrationMeasurement, installCalibrationDebugHook } from "./measurement";

const node = () => ({ connect: vi.fn(), disconnect: vi.fn() });
function setup(addModule: () => Promise<void> = vi.fn(async () => { throw new Error("worklet load failed"); })) {
  const track = { stop: vi.fn(), getSettings: () => ({ latency: 0.007 }) };
  const stream = { getTracks: () => [track], getAudioTracks: () => [track] };
  const getUserMedia = vi.fn(async () => stream);
  vi.stubGlobal("navigator", { mediaDevices: { getUserMedia } });
  const ctx = { baseLatency: 0.01, outputLatency: 0.02, createMediaStreamSource: vi.fn(node), audioWorklet: { addModule } };
  const audio = { context: () => ctx, resume: vi.fn(async () => {}) } as unknown as SharedAudio;
  return { audio, track, getUserMedia, ctx };
}
afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals(); });
describe("calibration input lifecycle", () => {
  it("does not ask until measurement starts, opens an unpublished raw selected input and cleans up after failure", async () => {
    const { audio, track, getUserMedia } = setup();
    const session = createCalibrationMeasurement({ inputDeviceId: "usb" }, audio);
    expect(getUserMedia).not.toHaveBeenCalled();
    expect(session.estimate()).toBe(30);
    await expect(session.measure(new AbortController().signal)).rejects.toThrow("worklet load failed");
    expect(getUserMedia).toHaveBeenCalledWith({ audio: { deviceId: { exact: "usb" }, echoCancellation: false, noiseSuppression: false, autoGainControl: false } });
    expect(session.estimate()).toBe(37);
    expect(track.stop).toHaveBeenCalledTimes(1);
  });
  it("abort releases a stream while the worklet is loading", async () => {
    let reject!: (error: Error) => void;
    const { audio, track } = setup(vi.fn(() => new Promise<void>((_, fail) => { reject = fail; })));
    const controller = new AbortController();
    const session = createCalibrationMeasurement({}, audio);
    const measured = session.measure(controller.signal);
    await vi.waitFor(() => expect(reject).toBeTypeOf("function"));
    controller.abort();
    expect(track.stop).toHaveBeenCalledTimes(1);
    reject(new Error("cancelled"));
    await expect(measured).rejects.toThrow("cancelled");
  });
  it("retries loading a recorder after a transient load failure", async () => {
    const load = vi.fn(async () => { throw new Error("load failed"); });
    const { audio } = setup(load);
    await expect(createCalibrationMeasurement({}, audio).measure(new AbortController().signal)).rejects.toThrow();
    await expect(createCalibrationMeasurement({}, audio).measure(new AbortController().signal)).rejects.toThrow();
    expect(load).toHaveBeenCalledTimes(2);
  });
  it("rejects a mismatched output pair before acquiring a mic", async () => {
    const { audio, getUserMedia } = setup();
    await expect(createCalibrationMeasurement({ outputDeviceId: "other" }, audio).measure(new AbortController().signal)).rejects.toThrow("Output device changed");
    expect(getUserMedia).not.toHaveBeenCalled();
  });
  it("installs no debug hook while perform is off", () => {
    vi.stubEnv("VITE_FEATURE_PERFORM", "false");
    const remove = installCalibrationDebugHook();
    expect("__loftCalibration" in globalThis).toBe(false);
    remove();
  });
});
