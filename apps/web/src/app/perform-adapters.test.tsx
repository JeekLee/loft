// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import type { PlaybackSession } from "@/entities/playback";
import type { Voice, VoiceState } from "@/entities/voice";
import { CalibrationHost } from "@/features/perform-calibration";
import { startPerformReceiver, startPerformSender } from "@/features/perform-voice";
import { showToast } from "@/shared/ui/toast";
import { sharedAudio } from "@/shared/lib/audio";
import { t } from "@/shared/lib/i18n";

import { createBrowserPerformAudio, createBrowserPerformCalibration } from "./perform-adapters";

vi.mock("@/shared/config/client-env", async (load) => {
  const actual = await load<typeof import("@/shared/config/client-env")>();
  return { ...actual, clientEnv: { ...actual.clientEnv, features: { ...actual.clientEnv.features, perform: true } } };
});
vi.mock("@/features/perform-voice", async (load) => {
  const actual = await load<typeof import("@/features/perform-voice")>();
  return { ...actual, startPerformSender: vi.fn(), startPerformReceiver: vi.fn() };
});
vi.mock("@/shared/ui/toast", async (load) => ({ ...await load<typeof import("@/shared/ui/toast")>(), showToast: vi.fn() }));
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
    store: createStore(() => ({ presentedNowPlaying: { item: { itemId: "song" }, startedAtServerMs: 0 } })),
    alignmentAvailable: vi.fn(() => true),
    songAnchor: vi.fn(() => anchor),
  } as unknown as PlaybackSession;
  const voice = {
    store: createStore(() => ({ status: "connected" })),
    setGainOverride: vi.fn(),
    setDucking: vi.fn(),
    requestMicPermission: vi.fn(async () => "granted"),
  } as unknown as Voice;
  const transport = { sender: { start: vi.fn(), stop: vi.fn() }, receiver: { start: vi.fn(), stop: vi.fn() } };
  const audio = createBrowserPerformAudio(playback, voice, transport);
  expect(audio.anchor({ item: { itemId: "song" }, startedAtServerMs: 0 } as never, false)).toBe(anchor);
  vi.mocked(playback.alignmentAvailable).mockReturnValue(false);
  expect(audio.anchor({ item: { itemId: "song" }, startedAtServerMs: 0 } as never, false)).toBeNull();
  audio.setDucking(0.4);
  audio.setGainOverride("performer", 0);
  audio.requestMicPermission();
  expect(voice.setDucking).toHaveBeenCalledWith(0.4);
  expect(voice.setGainOverride).toHaveBeenCalledWith("performer", 0);
  expect(voice.requestMicPermission).toHaveBeenCalledTimes(1);
  expect(audio.sender).toBe(transport.sender);
  expect(audio.receiver).toBe(transport.receiver);
  expect(createBrowserPerformAudio(playback, voice).receiver).toBeDefined();
});


it("connects real F7 lifecycle ports to F5 anchor, F6 hooks, R23 lease, mute ownership and failure feedback", async () => {
  const anchor = { ctxTimeAt: () => 1, songPosAt: () => 0, onMove: () => () => {} };
  const playback = { store: createStore(() => ({ presentedNowPlaying: null, state: null })), alignmentAvailable: () => true, songAnchor: () => anchor } as unknown as PlaybackSession;
  const release = vi.fn(async () => {});
  const voice = { store: createStore(() => ({ selectedInputId: "selected", status: "connected", subscribed: ["other"], audible: ["other"], muted: {} })),
    encodedAudio: { setSenderTransform: vi.fn(), setReceiverTap: vi.fn() },
    acquireMicLease: vi.fn(async () => ({ result: "on", release })), publishPerformTrack: vi.fn(),
    setGainOverride: vi.fn(), setDucking: vi.fn() } as unknown as Voice;
  const senderStop = vi.fn(async () => {}), receiverStop = vi.fn();
  vi.mocked(startPerformSender).mockReturnValue({ ready: Promise.resolve(true), stop: senderStop, stats: () => ({ locked: true, k: 1, stamped: 0, stopped: false }) });
  vi.mocked(startPerformReceiver).mockReturnValue({ ready: Promise.resolve(true), stop: receiverStop, drain: vi.fn(),
    stats: () => ({ chunks: 0, lateChunks: 0, minMarginMs: 0, p01MarginMs: 0, decoderThread: "worker", decoded: 0, untagged: 0, decoderResyncs: 0, pendingMetadata: 0, dropped: 0,
      drops: { unavailable: 0, stopped: 0, inaudible: 0, unmatched: 0, missingRtp: 0, invalidDuration: 0, backlog: 0, cleared: 0, decodeError: 0, outputError: 0, ringUnavailable: 0, reorder: 0 }, reorderWaitMs: 40, stopped: false }) });
  const audio = createBrowserPerformAudio(playback, voice);
  audio.sender!.start({ itemId: "song", anchor, latencyMs: 120 });
  const sent = vi.mocked(startPerformSender).mock.calls.at(-1)![0];
  expect(sent.anchor0).toBe(anchor); expect(sent.calibratedLatencyMs).toBe(120); expect(sent.deviceId).toBe("selected");
  const mic = sent.transport.suspendMicrophone(); await mic.ready; await mic.restore();
  expect(voice.acquireMicLease).toHaveBeenCalledWith("perform", "suspend"); expect(release).toHaveBeenCalledOnce();
  const report = vi.fn(), onAlignment = vi.fn(); audio.receiver!.start({ itemId: "song", performerId: "other", anchor, report, onAlignment });
  const received = vi.mocked(startPerformReceiver).mock.calls.at(-1)![0];
  expect(received.anchor).toBe(anchor); expect(received.hooks).toBe(voice.encodedAudio); expect(received.sendReport).toBe(report);
  expect(received.audibility.current()).toBe(true);
  expect(voice.setGainOverride).not.toHaveBeenCalled();
  received.setNetEqMuted(true); received.setNetEqMuted(false);
  expect(voice.setGainOverride).toHaveBeenNthCalledWith(1, "other", 0); expect(voice.setGainOverride).toHaveBeenNthCalledWith(2, "other", null);
  received.onError!(new Error("decoder failed"));
  expect(voice.setDucking).toHaveBeenCalledWith(null); expect(voice.setGainOverride).toHaveBeenLastCalledWith("other", null);
  expect(showToast).not.toHaveBeenCalled();
  expect(onAlignment).toHaveBeenLastCalledWith("fallback");
  audio.sender!.stop(); audio.receiver!.stop(); expect(senderStop).toHaveBeenCalledOnce(); expect(receiverStop).toHaveBeenCalledOnce();
});
