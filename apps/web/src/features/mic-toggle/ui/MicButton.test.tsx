// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createStore } from "zustand/vanilla";

import { type Voice, VoiceProvider, type VoiceState } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { clearToasts, toastStore } from "@/shared/ui/toast";

import { micTipMemory } from "../model/mic-tip";
import { MicButton } from "./MicButton";
import { StartAudioPill } from "./StartAudioPill";

beforeEach(stubChromiumCapabilities);

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

afterEach(() => {
  cleanup();
  clearToasts();
});

function fakeVoice(state: Partial<VoiceState> = {}) {
  const store = createStore<VoiceState>()(() => ({
    status: "connected",
    mic: "off",
    inputDevices: [],
    selectedInputId: null,
    canPlaybackAudio: true,
    participants: {},
    muted: {},
    subscribed: [], audible: [],
    ...state,
  }));
  const voice = {
    store,
    enableMic: vi.fn(async () => {
      store.setState({ mic: "on" });
      return "on" as const;
    }),
    disableMic: vi.fn(async () => store.setState({ mic: "off" })),
    startAudio: vi.fn(async () => store.setState({ canPlaybackAudio: true })),
  };
  return voice;
}

function setup(state: Partial<VoiceState> = {}) {
  const voice = fakeVoice(state);
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me", displayName: "루나", tag: "0427" }] }));
  render(
    <WorldProvider world={world}>
      <VoiceProvider voice={voice as unknown as Voice}>
        <MicButton />
        <StartAudioPill />
        <input />
      </VoiceProvider>
    </WorldProvider>,
  );
  return { voice, button: () => screen.getByRole("button", { name: t("voice.mic.label") }) };
}

const toasts = () => toastStore.getState().toasts.map((toast) => toast.message);

describe("MicButton", () => {
  it("starts off (R9): a toggle with an accessible name, its state as a tooltip and description", async () => {
    const { voice, button } = setup();
    expect(button().getAttribute("aria-pressed")).toBe("false");
    expect(button().getAttribute("title")).toBe(t("voice.mic.state.off"));
    // The hint is read once: title only (review V7 M8).
    expect(button().hasAttribute("aria-describedby")).toBe(false);
    await act(async () => fireEvent.click(button()));
    expect(voice.enableMic).toHaveBeenCalledTimes(1);
    expect(button().getAttribute("aria-pressed")).toBe("true");
    expect(button().dataset.state).toBe("on");
    await act(async () => fireEvent.click(button()));
    expect(voice.disableMic).toHaveBeenCalledTimes(1);
  });

  it("shows the live ring while I speak", () => {
    const { button } = setup({ mic: "on", participants: { me: { speaking: true, level: 0.6, micOn: true } } });
    expect(button().dataset.state).toBe("speaking");
    expect(button().getAttribute("title")).toBe(t("voice.mic.state.speaking"));
  });

  it("a refusal: crossed button, tooltip and a toast with the permission guidance; listening goes on", async () => {
    const { voice, button } = setup();
    voice.enableMic.mockImplementationOnce(async () => {
      voice.store.setState({ mic: "denied" });
      return "denied" as never;
    });
    await act(async () => fireEvent.click(button()));
    expect(button().dataset.state).toBe("denied");
    expect(button().getAttribute("aria-pressed")).toBe("false");
    expect(button().getAttribute("title")).toBe(t("voice.mic.state.denied"));
    expect(toasts()).toEqual([t("voice.mic.toast.denied")]);
    // Pressing again tries again (the person may have allowed it in the address bar meanwhile).
    await act(async () => fireEvent.click(button()));
    expect(voice.enableMic).toHaveBeenCalledTimes(2);
  });

  it("no mic on the device: unavailable and inert", async () => {
    const { voice, button } = setup({ mic: "unavailable" });
    expect(button().dataset.state).toBe("unavailable");
    expect(button().getAttribute("aria-disabled")).toBe("true");
    await act(async () => fireEvent.click(button()));
    expect(voice.enableMic).not.toHaveBeenCalled();
  });

  it("while voice connects the button is inert (still focusable for its tooltip)", async () => {
    const { voice, button } = setup({ status: "connecting" });
    expect(button().getAttribute("aria-disabled")).toBe("true");
    expect(button().hasAttribute("disabled")).toBe(false);
    expect(button().getAttribute("title")).toBe(t("voice.mic.state.connecting"));
    await act(async () => fireEvent.click(button()));
    expect(voice.enableMic).not.toHaveBeenCalled();
  });

  it("M toggles when focus is not in a text field", async () => {
    const { voice } = setup();
    await act(async () => fireEvent.keyDown(document.body, { code: "KeyM", key: "m" }));
    expect(voice.enableMic).toHaveBeenCalledTimes(1);
    await act(async () => fireEvent.keyDown(document.body, { code: "KeyM", key: "m" }));
    expect(voice.disableMic).toHaveBeenCalledTimes(1);
    await act(async () => fireEvent.keyDown(screen.getByRole("textbox"), { code: "KeyM", key: "m" }));
    expect(voice.enableMic).toHaveBeenCalledTimes(1);
  });
});

describe("StartAudioPill", () => {
  it("appears only while the browser blocks playback; one press starts audio", async () => {
    const { voice } = setup({ canPlaybackAudio: false });
    const pill = screen.getByRole("button", { name: t("voice.startAudio") });
    await act(async () => fireEvent.click(pill));
    expect(voice.startAudio).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("button", { name: t("voice.startAudio") })).toBeNull();
  });

  it("is absent when playback is allowed", () => {
    setup();
    expect(screen.queryByRole("button", { name: t("voice.startAudio") })).toBeNull();
  });
});

it("replaces the mic controls with a notice when voice APIs are absent", () => {
  vi.stubGlobal("RTCPeerConnection", undefined);
  const { voice } = setup();
  expect(screen.getByText(t("browserSupport.voiceUnavailable"))).toBeTruthy();
  expect(screen.queryByRole("button", { name: t("voice.mic.label") })).toBeNull();
  expect(voice.enableMic).not.toHaveBeenCalled();
});

describe("Bluetooth mic tip", () => {
  const phone = () => vi.stubGlobal("matchMedia", (query: string) => ({
    matches: !query.includes("orientation"), addEventListener: vi.fn(), removeEventListener: vi.fn(),
  }));
  it("does not show while off, after denial, or for a desktop USB input", async () => {
    const { voice, button } = setup();
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
    await act(async () => fireEvent.click(button()));
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
    phone();
    await act(async () => voice.store.setState({ mic: "denied" }));
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
  });
  it("shows for the selected Bluetooth input on desktop without blocking mic-on", async () => {
    vi.spyOn(micTipMemory, "claim").mockReturnValue(true);
    const enumerateDevices = vi.fn(async () => [{ kind: "audioinput", deviceId: "headset", label: "BT Headset" }]);
    vi.stubGlobal("navigator", { ...navigator, mediaDevices: { enumerateDevices, getUserMedia: vi.fn() } });
    const { button } = setup({ selectedInputId: "headset" });
    await act(async () => fireEvent.click(button()));
    expect(button().getAttribute("aria-pressed")).toBe("true");
    expect(screen.getByText(t("voice.mic.bluetoothTip"))).toBeTruthy();
  });
  it("enumeration failure does not fail desktop mic-on", async () => {
    vi.stubGlobal("navigator", { ...navigator, mediaDevices: { getUserMedia: vi.fn(), enumerateDevices: async () => { throw new Error("blocked"); } } });
    const { button } = setup();
    await act(async () => fireEvent.click(button()));
    expect(button().getAttribute("aria-pressed")).toBe("true");
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
  });
  it("does not show again on a second mic-on even without dismissal", async () => {
    phone();
    vi.spyOn(micTipMemory, "claim").mockReturnValueOnce(true).mockReturnValue(false);
    const { button } = setup();
    await act(async () => fireEvent.click(button()));
    expect(screen.getByText(t("voice.mic.bluetoothTip"))).toBeTruthy();
    await act(async () => fireEvent.click(button()));
    await act(async () => fireEvent.click(button()));
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
  });
  it("shows on the first phone mic-on, dismisses by keyboard click, and stays dismissed", async () => {
    phone();
    const { button } = setup();
    await act(async () => fireEvent.click(button()));
    const tip = screen.getByText(t("voice.mic.bluetoothTip"));
    expect(tip.closest('[role="status"]')).toBeTruthy();
    const dismiss = screen.getByRole("button", { name: t("voice.mic.dismissTip") });
    dismiss.focus();
    expect(document.activeElement).toBe(dismiss);
    await act(async () => fireEvent.click(dismiss));
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
    await act(async () => fireEvent.click(button()));
    await act(async () => fireEvent.click(button()));
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
    cleanup();
    setup({ mic: "on" });
    expect(screen.queryByText(t("voice.mic.bluetoothTip"))).toBeNull();
  });
});
