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
