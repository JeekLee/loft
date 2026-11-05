// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import {
  createIdentityMock,
  createPlaybackMock,
  createStudioMock,
  createUploadMock,
  type PlaybackMockOptions,
  mockViewers,
  type StudioMockOptions,
} from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

// Legacy page regressions remain covered with UI v2 disabled.
vi.mock("@/shared/config/features", async (original) => {
  const module = await original<typeof import("@/shared/config/features")>();
  return { features: { ...module.features, uiV2: false } };
});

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

function renderSettings(studio: StudioMockOptions = {}, playbackOptions: PlaybackMockOptions = {}) {
  const playback = createPlaybackMock(playbackOptions);
  server.use(
    ...createIdentityMock({ viewer: mockViewers.onboarded() }).handlers,
    ...createStudioMock(studio).handlers,
    ...createUploadMock({ uploads: [{ title: "내 곡", sizeBytes: 57 * 1024 * 1024 }] }).handlers,
    ...playback.handlers,
  );
  const router = createMemoryRouter(routes, { initialEntries: ["/settings"] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { playback };
}

const studioSection = () => screen.findByRole("region", { name: t("settings.studio.heading") });

describe("settings with playback on (M5 P9)", () => {
  it("has 내 업로드 right after 작업실, reachable as #my-uploads", async () => {
    renderSettings();
    const uploads = await screen.findByRole("region", { name: t("settings.uploads.heading") });
    expect(uploads.id).toBe("my-uploads");
    const headings = screen.getAllByRole("heading", { level: 2 }).map((h) => h.textContent);
    expect(headings.indexOf(t("settings.uploads.heading"))).toBe(headings.indexOf(t("settings.studio.heading")) + 1);
    expect(await within(uploads).findByText("57MB / 200MB")).toBeTruthy();
  });

  it("the owner sets 재생 지연 (0.4–1.5 s, 0.05 s steps) from the studio's current D", async () => {
    const { playback } = renderSettings({ studio: { name: "밤", floor: 2, slot: 1 } });
    const section = await studioSection();
    const slider = (await within(section).findByRole("slider", { name: t("settings.studio.delay.label") })) as HTMLInputElement;
    expect([slider.min, slider.max, slider.step, slider.value]).toEqual(["400", "1500", "50", "500"]);
    expect(within(section).getByText(t("settings.studio.delay.hint"))).toBeTruthy();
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
    renderSettings({ studio: { name: "밤", floor: 2, slot: 1 } }, { canManage: () => false });
    const section = await studioSection();
    const slider = (await within(section).findByRole("slider", { name: t("settings.studio.delay.label") })) as HTMLInputElement;
    expect(slider.value).toBe("500");
    expect(within(section).getByText(t("settings.studio.delay.unknown"))).toBeTruthy();
    // The real D is unknown: saving the default as it stands is allowed (review M5).
    expect((within(section).getByRole("button", { name: t("settings.studio.delay.save") }) as HTMLButtonElement).disabled).toBe(false);
    fireEvent.change(slider, { target: { value: "600" } });
    fireEvent.click(within(section).getByRole("button", { name: t("settings.studio.delay.save") }));
    expect((await within(section).findByRole("alert")).textContent).toBe(t("playback.error.forbidden"));
  });

  it("without a studio there is no 재생 지연 and no playback request", async () => {
    renderSettings();
    const section = await studioSection();
    await within(section).findByRole("textbox", { name: t("studio.apply.name") });
    expect(within(section).queryByRole("slider")).toBeNull();
    await waitFor(() => expect(requests).toContain("GET /api/me/uploads"));
    expect(requests.some((r) => r.includes("/playback"))).toBe(false);
  });
});
