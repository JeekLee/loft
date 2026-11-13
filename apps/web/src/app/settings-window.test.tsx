// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { createStore } from "zustand/vanilla";
import { type Voice, type VoiceState } from "@/entities/voice";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, expect, it, vi } from "vitest";

import { activeWindowStore, openSettings } from "@/features/game-shell";
import { createBulletinMock, createFriendsMock, createIdentityMock, createModerationMock, createPlaybackMock, createStudioMock, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { Providers } from "./providers";
import { routes } from "./router";

vi.hoisted(() => vi.stubEnv("VITE_FEATURE_PERFORM", "true"));

const mounted = vi.hoisted(() => ({ count: 0 }));
vi.mock("@/pages/home", async () => {
  const { useEffect } = await import("react");
  return { HomePage: () => {
    useEffect(() => { mounted.count++; }, []);
    return <div data-testid="world" />;
  } };
});
beforeEach(() => vi.stubEnv("VITE_FEATURE_PERFORM", "true"));
const server = setupServer();
const requests: string[] = [];
beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => requests.push(`${request.method} ${new URL(request.url).pathname}`));
});
afterEach(() => {

  cleanup(); server.resetHandlers(); requests.length = 0; mounted.count = 0;
  activeWindowStore.setState({ active: null });
});
afterAll(() => server.close());
function start(path = "/settings", admin = false, voice: Voice | null = null) {
  const viewer = admin ? mockViewers.admin() : mockViewers.onboarded();
  const playback = createPlaybackMock();
  server.use(...createBulletinMock().handlers, ...createFriendsMock().handlers, ...createIdentityMock({ viewer }).handlers,
    ...createModerationMock({ blocks: [{ userId: "blocked", name: "솔", tag: "1111", blockedAt: "2026-11-05T00:00:00Z" }] }).handlers,
    ...createStudioMock({ studio: { name: "밤", floor: 2, slot: 1 } }).handlers,
    ...playback.handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(<Providers queryClient={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    createRealtimeClient={null} createVoice={() => voice}><RouterProvider router={router} /></Providers>);
  return router;
}
it("deep links blocks and unblocks using the existing API; close keeps the world mounted", async () => {
  const router = start("/settings?tab=blocks");
  const tab = await screen.findByRole("tab", { name: t("settingsWindow.blocks") });
  expect(tab.getAttribute("aria-selected")).toBe("true");
  fireEvent.click(await screen.findByRole("button", { name: t("settings.blocks.unblockLabel", { display: "솔#1111" }) }));
  await screen.findByText(t("settings.blocks.empty"));
  expect(requests).toContain("DELETE /api/me/blocks/blocked");
  fireEvent.keyDown(document, { key: "Escape" });
  await waitFor(() => expect(router.state.location.pathname).toBe("/"));
  expect(screen.queryByRole("dialog")).toBeNull();
  expect(mounted.count).toBe(1);
});
it("nickname keeps the current tag and uses the existing nickname API", async () => {
  start();
  const input = await screen.findByRole("textbox", { name: t("settings.nickname.newName") });
  fireEvent.change(input, { target: { value: "새이름" } });
  fireEvent.click(screen.getByRole("button", { name: t("settings.nickname.submit") }));
  await screen.findByText(t("settings.nickname.renamed", { display: "새이름#1234" }));
  expect(requests).toContain("PUT /api/me/nickname");
});
it("legacy studio arrival replaces history, shows the hint once, and contains only calibration", async () => {
  const router = start("/settings?tab=studio");
  const tab = await screen.findByRole("tab", { name: "Perform" });
  await waitFor(() => expect(router.state.location.search).toBe("?tab=perform"));
  expect(router.state.historyAction).toBe("REPLACE");
  expect(tab.getAttribute("aria-selected")).toBe("true");
  // KI-056 (M21 G): `router.state` changes before React commits the render that reads the new `location.state`, so
  // every DOM check that depends on the redirect waits for the DOM itself. A synchronous `getByText` here failed
  // 1×/M19 under suite load, reproduced 3/20 at 4 slow cores (10-13) with 4 files in parallel.
  expect(await screen.findByText("작업실 신청은 1층 게시판, 관리는 작업실 컴퓨터에서 해요")).toBeTruthy();
  expect(screen.queryByRole("slider")).toBeNull();
  expect(screen.queryByRole("textbox")).toBeNull();
  expect(screen.queryByRole("button", { name: t("studio.apply.submit") })).toBeNull();
  expect(screen.queryByRole("button", { name: t("computer.giveBack") })).toBeNull();
  fireEvent.click(screen.getByRole("tab", { name: t("settingsWindow.account") }));
  fireEvent.click(screen.getByRole("tab", { name: "Perform" }));
  // Same lag (KI-056): the tab changes replace the location without `studioMoved`; this DOM wait is the assertion
  // (the hint renders outside the tab content, so it is present until that render commits). A hint that stays times out.
  await waitFor(() => expect(screen.queryByText("작업실 신청은 1층 게시판, 관리는 작업실 컴퓨터에서 해요")).toBeNull());
  fireEvent.click(screen.getByRole("button", { name: t("performCalibration.recalibrate") }));
  expect(await screen.findByRole("dialog", { name: t("performCalibration.title") })).toBeTruthy();
});
it("direct Perform entry has calibration without a relocation hint", async () => {
  start("/settings?tab=perform");
  // Retained from the retired studio-OFF suite: calibration is independent of studio screens.
  await screen.findByRole("dialog", { name: t("settingsWindow.title") });
  expect(screen.queryByRole("region", { name: "작업실" })).toBeNull();
  expect(screen.getByRole("tab", { name: "Perform" }).getAttribute("aria-selected")).toBe("true");
  expect(requests).not.toContain("GET /api/me/studio");
  expect(await screen.findByRole("button", { name: t("performCalibration.recalibrate") })).toBeTruthy();
  expect(screen.queryByText("작업실 신청은 1층 게시판, 관리는 작업실 컴퓨터에서 해요")).toBeNull();
});
it("unknown tabs fall back to profile", async () => {
  start("/settings?tab=unknown");
  expect((await screen.findByRole("tab", { name: t("settingsWindow.profile") })).getAttribute("aria-selected")).toBe("true");
});
it("account keeps delete confirmation, cancel focus and admin-only link", async () => {
  start("/settings?tab=account");
  const trigger = await screen.findByRole("button", { name: t("deleteAccount.button") });
  expect(screen.queryByRole("link", { name: t("home.openAdmin") })).toBeNull();
  fireEvent.click(trigger);
  const confirm = screen.getByRole("alertdialog", { name: t("deleteAccount.dialog.title") });
  expect(requests).not.toContain("DELETE /api/me");
  fireEvent.click(within(confirm).getByRole("button", { name: t("deleteAccount.dialog.cancel") }));
  expect(document.activeElement).toBe(trigger);
  expect(screen.getByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
});
it("shows the admin link for admins and updates shareable tab links", async () => {
  const router = start("/settings?tab=account", true);
  expect(await screen.findByRole("link", { name: t("home.openAdmin") })).toBeTruthy();
  fireEvent.click(screen.getByRole("tab", { name: t("settingsWindow.profile") }));
  await waitFor(() => expect(router.state.location.search).toBe("?tab=profile"));
});
it("programmatic opening restores trigger focus on close", async () => {
  start("/");
  await waitFor(() => expect(screen.getByTestId("world")).toBeTruthy());
  const trigger = document.createElement("button"); document.body.append(trigger); trigger.focus();
  await act(async () => openSettings("account"));
  fireEvent.click(await screen.findByRole("button", { name: t("common.close") }));
  expect(document.activeElement).toBe(trigger);
  trigger.remove();
});

it("profile reuses microphone permission and device selection without enabling the mic", async () => {
  const store = createStore<VoiceState>()(() => ({
    status: "connected", mic: "off", inputDevices: [{ deviceId: "usb", label: "" }],
    selectedInputId: null, canPlaybackAudio: true, participants: {}, muted: {}, audible: [], subscribed: [],
  }));
  const voice = {
    store, debugView: vi.fn(() => ({})), refreshInputDevices: vi.fn(async () => {}),
    requestMicPermission: vi.fn(async () => {
      store.setState({ inputDevices: [{ deviceId: "usb", label: "USB" }] });
      return "granted";
    }),
    selectInputDevice: vi.fn(async (id: string | null) => store.setState({ selectedInputId: id })),
  };
  start("/settings", false, voice as unknown as Voice);
  await act(async () => fireEvent.click(await screen.findByRole("button", { name: t("settings.mic.grant") })));
  expect(voice.requestMicPermission).toHaveBeenCalledOnce();
  await act(async () => fireEvent.change(screen.getByRole("combobox", { name: t("settings.mic.device") }), { target: { value: "usb" } }));
  expect(voice.selectInputDevice).toHaveBeenCalledWith("usb");
  expect(store.getState().mic).toBe("off");
});

it("account deletion still calls DELETE only after explicit confirmation", async () => {
  start("/settings?tab=account");
  fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));
  expect(requests).not.toContain("DELETE /api/me");
  fireEvent.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: t("deleteAccount.dialog.confirm") }));
  await waitFor(() => expect(requests).toContain("DELETE /api/me"));
});
it("delete confirmation owns the shared stack and document Escape returns to settings", async () => {
  start("/settings?tab=account");
  const trigger = await screen.findByRole("button", { name: t("deleteAccount.button") });
  trigger.focus();
  fireEvent.click(trigger);
  const confirmation = screen.getByRole("alertdialog");
  expect(confirmation.closest("body > div")?.hasAttribute("inert")).toBe(false);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("alertdialog")).toBeNull();
  expect(screen.getByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
  expect(document.activeElement).toBe(trigger);
});

it("deferred DELETE keeps confirmation on top through Escape and Tab, then displays the API error", async () => {
  start("/settings?tab=account");
  let finish!: () => void;
  const deferred = new Promise<void>((resolve) => { finish = resolve; });
  server.use(http.delete("*/api/me", async () => {
    await deferred;
    return HttpResponse.json({ code: "COM-500" }, { status: 500 });
  }));
  fireEvent.click(await screen.findByRole("button", { name: t("deleteAccount.button") }));
  const confirmation = screen.getByRole("alertdialog", { name: t("deleteAccount.dialog.title") });
  expect(confirmation.textContent).toContain(t("deleteAccount.dialog.body", { display: "루나#1234" }));
  fireEvent.click(within(confirmation).getByRole("button", { name: t("deleteAccount.dialog.confirm") }));
  await waitFor(() => expect(requests).toContain("DELETE /api/me"));
  await screen.findByRole("button", { name: t("deleteAccount.dialog.pending") });
  expect(within(confirmation).getAllByRole("button").every(button => (button as HTMLButtonElement).disabled)).toBe(true);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(confirmation.contains(document.activeElement)).toBe(true);
  for (const shiftKey of [false, true]) {
    fireEvent.keyDown(document, { key: "Tab", shiftKey });
    expect(confirmation.contains(document.activeElement)).toBe(true);
  }
  expect(screen.getByRole("alertdialog")).toBe(confirmation);
  const settings = document.querySelector(".game-window")!;
  expect(settings.closest("[inert]")).toBeTruthy();
  expect(settings.contains(document.activeElement)).toBe(false);
  expect(activeWindowStore.getState().active?.kind).toBe("settings");
  await act(async () => finish());
  expect((await within(confirmation).findByRole("alert")).textContent).toBe(t("deleteAccount.dialog.failed"));
  expect(screen.getByRole("alertdialog")).toBe(confirmation);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("alertdialog")).toBeNull();
  expect(screen.getByRole("dialog", { name: t("settingsWindow.title") })).toBeTruthy();
});

it("friends deep link shows the request toggle and persists its setting", async () => {
  const router = start("/settings?tab=friends");
  const toggle = await screen.findByRole("switch", { name: "친구 신청 받기" });
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(true);
  expect(screen.getByRole("tab", { name: "친구" }).getAttribute("aria-selected")).toBe("true");
  fireEvent.click(toggle);
  await waitFor(() => expect(requests).toContain("PUT /api/me/friend-settings"));
  expect((toggle as HTMLInputElement).checked).toBe(false);
  expect(router.state.location.search).toBe("?tab=friends");
});
