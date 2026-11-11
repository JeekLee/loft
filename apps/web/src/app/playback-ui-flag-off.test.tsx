// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import { viewerQueryKey } from "@/entities/viewer";
import { createBulletinMock, createIdentityMock, createStudioMock, type MockViewer, mockViewers, type StudioMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

// Explicit flag-off coverage: legacy links reach profile without Perform or playback controls.
vi.mock("@/shared/config/features", () => ({ features: { studios: true, voice: false, playback: false, perform: false } }));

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

function renderApp(path: string, viewer: MockViewer, studio: StudioMockOptions = {}) {
  server.use(...createIdentityMock({ viewer }).handlers, ...createStudioMock({ isAdmin: () => viewer.role === "ADMIN", ...studio }).handlers, ...createBulletinMock().handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  // These cases exercise flags/routes for an already authenticated viewer, not the login-loading transition.
  queryClient.setQueryData(viewerQueryKey, viewer);
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return router;
}

const noPlaybackRequests = () =>
  expect(requests.filter((r) => /uploads|playback|hall-playlist/u.test(r))).toEqual([]);

describe("playback and perform off: settings redirect and admin", () => {
  it("legacy studio settings replace to profile with a hint and no Perform tab", async () => {
    const router = renderApp("/settings?tab=studio", mockViewers.onboarded(), { studio: { name: "밤", floor: 2, slot: 1 } });
    expect(await screen.findByText("작업실 신청은 1층 게시판, 관리는 작업실 컴퓨터에서 해요")).toBeTruthy();
    expect(screen.queryByRole("tab", { name: "Perform" })).toBeNull();
    expect(screen.getByRole("tab", { name: t("settingsWindow.profile") }).getAttribute("aria-selected")).toBe("true");
    expect(screen.queryByRole("slider")).toBeNull();
    expect(router.state.location.search).toBe("?tab=profile");
    expect(router.state.historyAction).toBe("REPLACE");
    noPlaybackRequests();
  });

  it("admin: the 공개 작업실 placeholder and no 1층 플레이리스트 tab", async () => {
    renderApp("/admin", { ...mockViewers.onboarded(), role: "ADMIN" });
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.public") }));
    expect(within(await screen.findByRole("tabpanel")).getByText(t("admin.public.placeholder"))).toBeTruthy();
    expect(screen.queryByRole("tab", { name: t("admin.tabs.hall") })).toBeNull();
    expect(screen.getAllByRole("tab")).toHaveLength(5);
    noPlaybackRequests();
  });
});

it("playlist flag off has no public studio music tab", async () => {
  renderApp("/admin", { ...mockViewers.onboarded(), role: "ADMIN" });
  await screen.findByRole("tab", { name: t("admin.tabs.public") });
  expect(screen.queryByRole("tab", { name: "공개 작업실 음악" })).toBeNull();
});
