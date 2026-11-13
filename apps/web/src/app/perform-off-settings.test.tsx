// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import { viewerQueryKey } from "@/entities/viewer";
import { createBulletinMock, createIdentityMock, createStudioMock, type MockViewer, mockViewers, type StudioMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

// Perform remains a capability gate: legacy links reach profile when it is off.
vi.mock("@/shared/config/features", () => ({ features: { voice: false, perform: false } }));

const server = setupServer();

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
});
beforeEach(() => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  server.resetHandlers();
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


describe("perform off: settings redirect", () => {
  it("legacy studio settings replace to profile with a hint and no Perform tab", async () => {
    const router = renderApp("/settings?tab=studio", mockViewers.onboarded(), { studio: { name: "밤", floor: 2, slot: 1 } });
    expect(await screen.findByText("작업실 신청은 1층 게시판, 관리는 작업실 컴퓨터에서 해요")).toBeTruthy();
    expect(screen.queryByRole("tab", { name: "Perform" })).toBeNull();
    expect(screen.getByRole("tab", { name: t("settingsWindow.profile") }).getAttribute("aria-selected")).toBe("true");
    expect(screen.queryByRole("slider")).toBeNull();
    expect(router.state.location.search).toBe("?tab=profile");
    expect(router.state.historyAction).toBe("REPLACE");
  });

});
