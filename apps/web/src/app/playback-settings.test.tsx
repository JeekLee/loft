// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import {
  createIdentityMock,
  createLibraryMock,
  createBulletinMock,
  createPlaybackMock,
  createStudioMock,
  createUploadMock,
  type PlaybackMockOptions,
  mockViewers,
  type StudioMockOptions,
} from "@/shared/api/mocks";
import { StudioDelaySetting } from "@/features/playback-delay";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";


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
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

function renderSettings(studio: StudioMockOptions = {}, playbackOptions: PlaybackMockOptions = {}, path = "/settings?tab=perform") {
  const playback = createPlaybackMock(playbackOptions);
  server.use(
    ...createIdentityMock({ viewer: mockViewers.onboarded() }).handlers,
    ...createStudioMock(studio).handlers,
    ...createUploadMock({ uploads: [{ title: "내 곡", sizeBytes: 57 * 1024 * 1024 }] }).handlers,
    ...playback.handlers,
    ...createLibraryMock().handlers,
    ...createBulletinMock().handlers,
  );
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { playback };
}

function renderDelay(playbackOptions: PlaybackMockOptions = {}) {
  const playback = createPlaybackMock(playbackOptions);
  const studioId = "studio-1";
  server.use(...playback.handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><section aria-label={t("settings.studio.delay.label")}><StudioDelaySetting studioId={studioId} /></section></QueryClientProvider>);
  return { playback };
}
const studioSection = () => screen.findByRole("region", { name: t("settings.studio.delay.label") });

describe("studio computer delay and settings boundaries", () => {
  it("opens 내 노래 inventory from #my-uploads with the same upload quota", async () => {
    renderSettings({}, {}, "/#my-uploads");
    const uploads = await screen.findByRole("dialog", { name: t("inventory.title") });
    expect(within(uploads).getByRole("tab", { name: t("inventory.songs") }).getAttribute("aria-selected")).toBe("true");
    expect(await within(uploads).findByText(/mp3 57 \/ 200 MB/u)).toBeTruthy();
  });

  it("the owner sets 재생 지연 (0.4–1.5 s, 0.05 s steps) from the studio's current D", async () => {
    const { playback } = renderDelay();
    const section = await studioSection();
    const slider = (await within(section).findByRole("slider", { name: t("computer.delayLabel") })) as HTMLInputElement;
    expect([slider.min, slider.max, slider.step, slider.value]).toEqual(["400", "1500", "50", "500"]);
    expect(within(section).getByText(t("computer.delayHint"))).toBeTruthy();
    const save = within(section).getByRole("button", { name: t("settings.studio.delay.save") });
    expect((save as HTMLButtonElement).disabled).toBe(true);

    fireEvent.change(slider, { target: { value: "750" } });
    expect(within(section).getByText(t("settings.studio.delay.value", { seconds: "0.75" }))).toBeTruthy();
    fireEvent.click(save);

    expect(await within(section).findByText(t("settings.studio.delay.saved", { seconds: "0.75" }))).toBeTruthy();
    const studioId = requests.find((r) => r.startsWith("PUT /api/studios/"))?.split("/")[3];
    expect(studioId).toBeTruthy();
    expect(playback.dto(`studio:${studioId}`).listenerDelayMs).toBe(750);
  });

  it("shows the default 0.5 s with a note when the current D can't be read", async () => {
    renderDelay({ canManage: () => false });
    const section = await studioSection();
    const slider = (await within(section).findByRole("slider", { name: t("computer.delayLabel") })) as HTMLInputElement;
    expect(slider.value).toBe("500");
    expect(within(section).getByText(t("settings.studio.delay.unknown"))).toBeTruthy();
    // The real D is unknown: saving the default as it stands is allowed (review M5).
    expect((within(section).getByRole("button", { name: t("settings.studio.delay.save") }) as HTMLButtonElement).disabled).toBe(false);
    fireEvent.change(slider, { target: { value: "600" } });
    fireEvent.click(within(section).getByRole("button", { name: t("settings.studio.delay.save") }));
    expect((await within(section).findByRole("alert")).textContent).toBe(t("playback.error.forbidden"));
  });

  it("settings no longer request studio playback or offer studio controls", async () => {
    renderSettings({ studio: { name: "밤", floor: 2, slot: 1 } });
    await screen.findByRole("dialog", { name: t("settingsWindow.title") });
    expect(screen.queryByRole("slider")).toBeNull();
    expect(screen.queryByRole("button", { name: t("computer.giveBack") })).toBeNull();
    expect(requests.some((r) => r.includes("/playback"))).toBe(false);
  });
});
