import { expect, it, vi } from "vitest";

import type { Voice } from "@/entities/voice";

import { createPerformVoiceTransport } from "./transport";

it("uses F9's shared perform/suspend lease and awaits its release", async () => {
  const release = vi.fn(async () => {});
  const acquireMicLease = vi.fn(async () => ({ result: "on" as const, release }));
  const fallback = vi.fn();
  const voice = { acquireMicLease, suspendMicrophoneForPerform: fallback } as unknown as Voice & { acquireMicLease: typeof acquireMicLease };
  const scope = createPerformVoiceTransport(voice).suspendMicrophone();
  await scope.ready; await scope.restore();
  expect(acquireMicLease).toHaveBeenCalledExactlyOnceWith("perform", "suspend");
  expect(release).toHaveBeenCalledOnce(); expect(fallback).not.toHaveBeenCalled();
});
it("surfaces a failed acquisition and a failed async restoration", async () => {
  const release = vi.fn(async () => { throw new Error("restore denied"); });
  const voice = { acquireMicLease: async () => ({ result: "denied" as const, release }) } as unknown as Voice & { acquireMicLease(): Promise<{ result: "denied"; release(): Promise<void> }> };
  const scope = createPerformVoiceTransport(voice).suspendMicrophone();
  await expect(scope.ready).rejects.toThrow("PRF-microphone: denied");
  await expect(scope.restore()).rejects.toThrow("restore denied");
});

it("natural draining survives source unpublication, while authorization, personal mute and disconnect still close it", async () => {
  const { createStore } = await import("zustand/vanilla");
  const { createPerformAudibility } = await import("./transport");
  const store = createStore(() => ({ status: "connected", muted: {} as Record<string, true>, subscribed: ["singer"], audible: ["singer"] }));
  let natural = false;
  const audibility = createPerformAudibility({ store } as unknown as Voice, "singer", () => natural);
  expect(audibility.current()).toBe(true);
  store.setState({ subscribed: [] }); expect(audibility.current()).toBe(false);
  natural = true; expect(audibility.current()).toBe(true); // sender unpublishes before the empty stage arrives
  audibility.drain!(); natural = false; expect(audibility.current()).toBe(true);
  store.setState({ muted: { singer: true } }); expect(audibility.current()).toBe(false);
  store.setState({ muted: {}, audible: [] }); expect(audibility.current()).toBe(false); // block/revocation
  store.setState({ audible: ["singer"], status: "reconnecting" }); expect(audibility.current()).toBe(false);
});
