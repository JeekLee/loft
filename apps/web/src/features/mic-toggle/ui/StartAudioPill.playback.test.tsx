// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { type Voice, VoiceProvider, type VoiceState } from "@/entities/voice";
import { audioUnlock } from "@/shared/lib/audio";
import { t } from "@/shared/lib/i18n";

import { StartAudioPill } from "./StartAudioPill";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

afterEach(() => {
  cleanup();
  audioUnlock.reset();
});

function fakeVoice(canPlaybackAudio: boolean) {
  const store = createStore<VoiceState>()(() => ({
    status: "connected",
    mic: "off",
    inputDevices: [],
    selectedInputId: null,
    canPlaybackAudio,
    participants: {},
    muted: {},
    subscribed: [], audible: [],
  }));
  return { store, startAudio: vi.fn(async () => store.setState({ canPlaybackAudio: true })) };
}

const pill = () => screen.queryByRole("button", { name: t("voice.startAudio") });

describe("StartAudioPill with playback (one pill for voice and music)", () => {
  it("shows while music is blocked without a voice session (e.g. unsupported capabilities)", async () => {
    render(
      <VoiceProvider voice={null}>
        <StartAudioPill />
      </VoiceProvider>,
    );
    expect(pill()).toBeNull();
    const resume = vi.fn();
    act(() => audioUnlock.report("playback", resume));
    expect(pill()).not.toBeNull();
    await act(async () => fireEvent.click(pill()!));
    expect(resume).toHaveBeenCalledTimes(1);
    expect(pill()).toBeNull();
  });

  it("one click resumes the music and voice together", async () => {
    const voice = fakeVoice(false);
    render(
      <VoiceProvider voice={voice as unknown as Voice}>
        <StartAudioPill />
      </VoiceProvider>,
    );
    const resume = vi.fn();
    act(() => audioUnlock.report("playback", resume));
    expect(screen.getAllByRole("button", { name: t("voice.startAudio") })).toHaveLength(1);
    await act(async () => fireEvent.click(pill()!));
    expect(resume).toHaveBeenCalledTimes(1);
    expect(voice.startAudio).toHaveBeenCalledTimes(1);
    expect(pill()).toBeNull();
  });

  it("shows while only voice is blocked, as before", () => {
    const voice = fakeVoice(false);
    render(
      <VoiceProvider voice={voice as unknown as Voice}>
        <StartAudioPill />
      </VoiceProvider>,
    );
    expect(pill()).not.toBeNull();
  });
});
