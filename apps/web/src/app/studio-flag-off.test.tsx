// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import { createIdentityMock, createStudioMock, type MockViewer, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";

// Studio allocation screens are gated separately from per-device perform calibration.
vi.mock("@/shared/config/features", () => ({ features: { studios: false, perform: true } }));

vi.hoisted(() => vi.stubEnv("VITE_FEATURE_PERFORM", "true"));

const server = setupServer();
const requests: string[] = [];

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => {
    requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
});
beforeEach(() => {
  vi.stubEnv("VITE_FEATURE_PERFORM", "true");
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

function renderApp(path: string, viewer: MockViewer) {
  const notices = [
    { id: "n1", kind: "APPROVED" as const, studioName: "방", reason: null, floor: 2, slot: 1, createdAt: "2026-11-05T00:00:00Z" },
  ];
  server.use(...createIdentityMock({ viewer }).handlers, ...createStudioMock({ notices }).handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return router;
}

const home = () => screen.findByRole("region", { name: t("world.map.region") });

describe("studios flag off", () => {
  it("settings has calibration when perform is on even with studios off", async () => {
    renderApp("/settings?tab=perform", mockViewers.onboarded());
    await screen.findByRole("dialog", { name: t("settingsWindow.title") });
    expect(screen.queryByRole("region", { name: "작업실" })).toBeNull();
    expect(await screen.findByRole("button", { name: t("performCalibration.recalibrate") })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Perform" }).getAttribute("aria-selected")).toBe("true");
    expect(requests).not.toContain("GET /api/me/studio");
  });

  it("home has no notice card, no admin link (even for an ADMIN) and never fetches /api/me/studio", async () => {
    renderApp("/", mockViewers.admin());
    await home();
    await waitFor(() => expect(requests).toContain("GET /api/me"));
    expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull();
    expect(screen.queryByRole("link", { name: t("home.openAdmin") })).toBeNull();
    expect(requests).not.toContain("GET /api/me/studio");
  });

  it("/admin falls through to the * redirect home, even for an ADMIN", async () => {
    const router = renderApp("/admin", mockViewers.admin());
    await home();
    expect(router.state.location.pathname).toBe("/");
    expect(screen.queryByRole("heading", { level: 1, name: t("admin.title") })).toBeNull();
  });
});
