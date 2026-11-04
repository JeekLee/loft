import { afterEach, describe, expect, it, vi } from "vitest";

import { createClientEventRecorder } from "./record-client-event";

describe("createClientEventRecorder", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("records events with the injected time", () => {
    const recorder = createClientEventRecorder({ now: () => 42, log: null });

    recorder.record("message_decode_failed", { bytes: 3 });

    expect(recorder.events()).toEqual([{ name: "message_decode_failed", at: 42, data: { bytes: 3 } }]);
  });

  it("keeps only the most recent events in a ring buffer", () => {
    let t = 0;
    const recorder = createClientEventRecorder({ now: () => t++, log: null, capacity: 3 });

    for (const name of ["a", "b", "c", "d", "e"]) recorder.record(name);

    expect(recorder.events().map((e) => e.name)).toEqual(["c", "d", "e"]);
  });

  it("defaults to a 200 event buffer", () => {
    const recorder = createClientEventRecorder({ now: () => 0, log: null });

    for (let i = 0; i < 250; i++) recorder.record(`e${i}`);

    const events = recorder.events();
    expect(events).toHaveLength(200);
    expect(events[0]?.name).toBe("e50");
    expect(events[199]?.name).toBe("e249");
  });

  it("logs each event when a logger is given (dev mode)", () => {
    const log = vi.fn();
    const recorder = createClientEventRecorder({ now: () => 7, log });

    recorder.record("socket_open");

    expect(log).toHaveBeenCalledWith("[loft]", "socket_open", { name: "socket_open", at: 7 });
  });

  it("exposes the buffer as window.__LOFT_E2E__.events", () => {
    const fakeWindow: { __LOFT_E2E__?: { events?: unknown } } = {};
    vi.stubGlobal("window", fakeWindow);
    const recorder = createClientEventRecorder({ now: () => 1, log: null });

    recorder.record("socket_open");

    expect(fakeWindow.__LOFT_E2E__?.events).toEqual([{ name: "socket_open", at: 1 }]);
  });

  it("does not throw when there is no window (node)", () => {
    expect(typeof window).toBe("undefined");
    const recorder = createClientEventRecorder({ now: () => 1, log: null });

    expect(() => recorder.record("x")).not.toThrow();
  });
});

describe("recordClientEvent", () => {
  it("is exported from the slice entry and records without throwing", async () => {
    const { recordClientEvent } = await import("./index");

    expect(() => recordClientEvent("socket_open", { attempt: 0 })).not.toThrow();
  });
});
