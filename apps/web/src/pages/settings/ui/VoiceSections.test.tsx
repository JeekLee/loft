// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import type { BlockedUser } from "@/shared/api/moderation";
import { type Voice, VoiceProvider, type VoiceState } from "@/entities/voice";
import { createModerationMock, type ModerationMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { BlockListSection } from "./BlockListSection";
import { MicSection } from "./MicSection";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

function fakeVoice(state: Partial<VoiceState> = {}) {
  const store = createStore<VoiceState>()(() => ({
    status: "connected",
    mic: "off",
    inputDevices: [{ deviceId: "default", label: "" }],
    selectedInputId: null,
    canPlaybackAudio: true,
    participants: {},
    muted: {},
    subscribed: [],
    ...state,
  }));
  return {
    store,
    refreshInputDevices: vi.fn(async () => {}),
    selectInputDevice: vi.fn(async (id: string | null) => store.setState({ selectedInputId: id })),
    requestMicPermission: vi.fn(async () => {
      store.setState({ inputDevices: [{ deviceId: "default", label: "기본 - 내장 마이크" }, { deviceId: "usb", label: "USB 마이크" }] });
      return "granted" as const;
    }),
  };
}

function renderMic(state: Partial<VoiceState> = {}) {
  const voice = fakeVoice(state);
  render(
    <VoiceProvider voice={voice as unknown as Voice}>
      <MicSection />
    </VoiceProvider>,
  );
  return voice;
}

describe("settings 마이크", () => {
  it("before the permission: unnamed devices, the hint that names come later, and 권한 허용", async () => {
    const voice = renderMic({ inputDevices: [{ deviceId: "default", label: "" }, { deviceId: "x", label: "" }] });
    expect(voice.refreshInputDevices).toHaveBeenCalled();
    const select = screen.getByRole("combobox", { name: t("settings.mic.device") });
    expect(within(select).getAllByRole("option").map((o) => o.textContent)).toEqual([
      t("settings.mic.default"),
      t("settings.mic.unnamed", { number: 1 }),
      t("settings.mic.unnamed", { number: 2 }),
    ]);
    expect(screen.getByText(t("settings.mic.labelsHint"))).toBeTruthy();
    await act(async () => fireEvent.click(screen.getByRole("button", { name: t("settings.mic.grant") })));
    expect(voice.requestMicPermission).toHaveBeenCalledTimes(1);
    // Granted: the names show and the button goes away.
    expect(within(select).getAllByRole("option").map((o) => o.textContent)).toEqual([
      t("settings.mic.default"),
      "기본 - 내장 마이크",
      "USB 마이크",
    ]);
    expect(screen.queryByRole("button", { name: t("settings.mic.grant") })).toBeNull();
  });

  it("selects a device (persisted by the voice session); the default is the empty choice", async () => {
    const voice = renderMic({ inputDevices: [{ deviceId: "usb", label: "USB 마이크" }] });
    const select = screen.getByRole("combobox", { name: t("settings.mic.device") });
    await act(async () => fireEvent.change(select, { target: { value: "usb" } }));
    expect(voice.selectInputDevice).toHaveBeenLastCalledWith("usb");
    expect((select as HTMLSelectElement).value).toBe("usb");
    await act(async () => fireEvent.change(select, { target: { value: "" } }));
    expect(voice.selectInputDevice).toHaveBeenLastCalledWith(null);
  });

  it("a failed switch is said inline", async () => {
    const voice = renderMic({ inputDevices: [{ deviceId: "usb", label: "USB 마이크" }] });
    voice.selectInputDevice.mockRejectedValueOnce(new Error("busy"));
    await act(async () => fireEvent.change(screen.getByRole("combobox", { name: t("settings.mic.device") }), { target: { value: "usb" } }));
    expect(screen.getByRole("alert").textContent).toBe(t("settings.mic.switchFailed"));
  });

  it("a refused permission says how to allow it", () => {
    renderMic({ mic: "denied" });
    expect(screen.getByRole("alert").textContent).toBe(t("settings.mic.denied"));
  });

  it("no mic at all: says so, no select", () => {
    renderMic({ mic: "unavailable", inputDevices: [] });
    expect(screen.getByText(t("settings.mic.unavailable"))).toBeTruthy();
    expect(screen.queryByRole("button", { name: t("settings.mic.grant") })).toBeNull();
  });
});

function renderBlocks(options: ModerationMockOptions = {}) {
  const mock = createModerationMock(options);
  server.use(...mock.handlers);
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}>
      <BlockListSection />
    </QueryClientProvider>,
  );
  return mock;
}

const blocked = (userId: string, name: string | null, tag: string | null): BlockedUser => ({
  userId,
  name,
  tag,
  blockedAt: "2026-11-05T00:00:00Z",
});

describe("settings 차단 목록", () => {
  it("empty state", async () => {
    renderBlocks();
    expect(await screen.findByText(t("settings.blocks.empty"))).toBeTruthy();
  });

  it("lists name#tag (a deleted account by a placeholder) and 해제 removes one", async () => {
    const mock = renderBlocks({ blocks: [blocked("u2", "솔", "1111"), blocked("u9", null, null)] });
    const list = await screen.findByRole("list", { name: t("settings.blocks.list") });
    expect(within(list).getAllByRole("listitem").map((li) => li.querySelector("[data-blocked-name]")?.textContent)).toEqual([
      "솔#1111",
      t("settings.blocks.deleted"),
    ]);
    await act(async () =>
      fireEvent.click(screen.getByRole("button", { name: t("settings.blocks.unblockLabel", { display: "솔#1111" }) })),
    );
    await waitFor(() => expect(within(list).getAllByRole("listitem")).toHaveLength(1));
    expect(mock.calls).toContain("DELETE /api/me/blocks/u2");
  });

  it("429 on 해제: 잠시 후 다시 시도해 주세요, the person stays", async () => {
    renderBlocks({
      blocks: [blocked("u2", "솔", "1111")],
      failures: { unblock: [{ status: 429, code: "COM-429", retryAfterSeconds: 20 }] },
    });
    const button = await screen.findByRole("button", { name: t("settings.blocks.unblockLabel", { display: "솔#1111" }) });
    await act(async () => fireEvent.click(button));
    expect((await screen.findByRole("alert")).textContent).toBe(t("moderation.error.tooMany"));
    expect(screen.getByRole("list", { name: t("settings.blocks.list") }).textContent).toContain("솔#1111");
  });

  it("a failed load offers a retry", async () => {
    renderBlocks({ failures: { list: [{ status: 500, code: "COM-500" }] } });
    expect((await screen.findByRole("alert")).textContent).toContain(t("settings.blocks.loadFailed"));
    await act(async () => fireEvent.click(screen.getByRole("button", { name: t("settings.blocks.retry") })));
    expect(await screen.findByText(t("settings.blocks.empty"))).toBeTruthy();
  });
});
