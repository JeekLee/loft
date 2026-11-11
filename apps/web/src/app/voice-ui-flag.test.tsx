// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";

import { createStore } from "zustand/vanilla";

import type { Voice, VoiceState } from "@/entities/voice";
import { createIdentityMock, createModerationMock, createStudioMock, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

// VITE_FEATURE_VOICE per test (ruling R17): off = the production build today.
beforeEach(stubChromiumCapabilities);

const flags = vi.hoisted(() => ({ voice: false }));
vi.mock("@/shared/config/features", () => ({
  features: {
    studios: false,
    get voice() {
      return flags.voice;
    },
  },
}));
vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer();
const requests: string[] = [];

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => {
    requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
});
beforeEach(() => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  delete (window as { __loftVoice?: unknown }).__loftVoice;
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

const fakeVoice = () =>
  ({
    store: createStore<VoiceState>()(() => ({
      status: "off",
      mic: "off",
      inputDevices: [],
      selectedInputId: null,
      canPlaybackAudio: false,
      participants: {},
      muted: {},
      subscribed: [], audible: [],
    })),
    refreshInputDevices: vi.fn(async () => {}),
    debugView: () => ({}),
  }) as unknown as Voice;

function renderApp(path: string) {
  const viewer = mockViewers.onboarded();
  server.use(
    ...createIdentityMock({ viewer }).handlers,
    ...createStudioMock().handlers,
    ...createModerationMock({ selfUserId: viewer.id }).handlers,
  );
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null} createVoice={() => (flags.voice ? fakeVoice() : null)}>
      <RouterProvider router={router} />
    </Providers>,
  );
}

const home = () => screen.findByRole("region", { name: t("world.map.region") });
const micButton = () => screen.queryByRole("button", { name: t("voice.mic.label") });
const startAudio = () => screen.queryByRole("button", { name: t("voice.startAudio") });
const settingsTitle = () => screen.findByRole("dialog", { name: t("settingsWindow.title") });
const section = (key: "settings.mic.heading" | "settings.blocks.heading") => screen.queryByRole("region", { name: t(key) });

// The people tab's voice parts need a joined world (no socket here): PeoplePanel.voice.test.tsx and
// PeoplePanel.flag-off.test.tsx cover them on and off.
describe("voice UI flag (M3 V7, ruling R17)", () => {
  it("off: home has no mic button and no 소리 켜기; the emote bar is as before", async () => {
    flags.voice = false;
    renderApp("/");
    await home();
    expect(screen.getByRole("toolbar", { name: t("world.emote.bar") })).toBeTruthy();
    expect(micButton()).toBeNull();
    expect(startAudio()).toBeNull();
    await waitFor(() => expect(requests).toContain("GET /api/me"));
    expect(requests).not.toContain("GET /api/me/blocks");
    expect(requests).not.toContain("POST /api/voice/token");
  });

  it("off: settings has no 마이크 or 차단 목록 and never fetches the block list", async () => {
    flags.voice = false;
    renderApp("/settings");
    await settingsTitle();
    await waitFor(() => expect(requests).toContain("GET /api/me"));
    expect(section("settings.mic.heading")).toBeNull();
    expect(section("settings.blocks.heading")).toBeNull();
    expect(requests).not.toContain("GET /api/me/blocks");
  });

  it("on: the mic button next to the emote bar and 소리 켜기 while playback is blocked", async () => {
    flags.voice = true;
    renderApp("/");
    await home();
    expect(micButton()).toBeTruthy();
    expect(startAudio()).toBeTruthy();
  });

  it("on: settings has 마이크 and 차단 목록", async () => {
    flags.voice = true;
    renderApp("/settings");
    await settingsTitle();
    expect(section("settings.mic.heading")).toBeTruthy();
    fireEvent.click(screen.getByRole("tab", { name: t("settingsWindow.blocks") }));
    expect(section("settings.blocks.heading")).toBeTruthy();
    expect(screen.queryByRole("heading", { name: t("settings.blocks.heading") })).toBeNull();
    expect(await screen.findByText(t("settings.blocks.empty"))).toBeTruthy();
  });
});
