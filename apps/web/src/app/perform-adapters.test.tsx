// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import type { PlaybackSession } from "@/entities/playback";
import type { Voice, VoiceState } from "@/entities/voice";
import { CalibrationHost } from "@/features/perform-calibration";
import { sharedAudio } from "@/shared/lib/audio";
import { t } from "@/shared/lib/i18n";

import { createBrowserPerformAudio, createBrowserPerformCalibration } from "./perform-adapters";

vi.mock("@/shared/config/client-env", async (load) => {
  const actual = await load<typeof import("@/shared/config/client-env")>();
  return { ...actual, clientEnv: { ...actual.clientEnv, features: { ...actual.clientEnv.features, perform: true } } };
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  localStorage.clear();
});

it("reads the F8 device-pair storage and opens the real host; cancellation stays false", async () => {
  vi.spyOn(sharedAudio, "context").mockReturnValue({ baseLatency: 0.02, outputLatency: 0.03 } as AudioContext);
  const store = createStore<VoiceState>()(() => ({ selectedInputId: "mic-a" }) as VoiceState);
  const adapter = createBrowserPerformCalibration({ store } as Voice);
  render(<CalibrationHost now={() => 1000} />);
  expect(adapter.getLatency()).toBeNull();
  let pending!: Promise<boolean>;
  act(() => {
    pending = adapter.open();
  });
  expect(screen.getByRole("dialog", { name: t("performCalibration.title") })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("performCalibration.skip") }));
  fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
  expect(await pending).toBe(true);
  expect(adapter.getLatency()).toBe(50);
  store.setState({ selectedInputId: "mic-b" });
  expect(adapter.getLatency()).toBeNull();
  act(() => {
    pending = adapter.open();
  });
  fireEvent.click(screen.getByRole("button", { name: t("common.close") }));
  expect(await pending).toBe(false);
});

it("looks up the shared F5 anchor and delegates F6 gains/permission, with F7 alone remaining injectable", () => {
  const anchor = { ctxTimeAt: () => 1, songPosAt: () => 0, onMove: () => () => {} };
  const playback = {
    alignmentAvailable: vi.fn(() => true),
    songAnchor: vi.fn(() => anchor),
  } as unknown as PlaybackSession;
  const voice = {
    setGainOverride: vi.fn(),
    setDucking: vi.fn(),
    requestMicPermission: vi.fn(async () => "granted"),
  } as unknown as Voice;
  const transport = { sender: { start: vi.fn(), stop: vi.fn() }, receiver: { start: vi.fn(), stop: vi.fn() } };
  const audio = createBrowserPerformAudio(playback, voice, transport);
  expect(audio.anchor({} as never, false)).toBe(anchor);
  vi.mocked(playback.alignmentAvailable).mockReturnValue(false);
  expect(audio.anchor({} as never, false)).toBeNull();
  audio.setDucking(0.4);
  audio.setGainOverride("performer", 0);
  audio.requestMicPermission();
  expect(voice.setDucking).toHaveBeenCalledWith(0.4);
  expect(voice.setGainOverride).toHaveBeenCalledWith("performer", 0);
  expect(voice.requestMicPermission).toHaveBeenCalledTimes(1);
  expect(audio.sender).toBe(transport.sender);
  expect(audio.receiver).toBe(transport.receiver);
  expect(createBrowserPerformAudio(playback, voice).receiver).toBeUndefined();
});
