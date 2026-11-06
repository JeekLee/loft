// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import { createBulletinMock, createIdentityMock, createStudioMock, type MockViewer, mockViewers } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { activeWindowStore, closeBoard, openBoard, openComputer } from "@/features/game-shell";
import { createWorld, WorldProvider } from "@/entities/world";
import { BoardWindow } from "@/widgets/board-window";
import { QueryClientProvider } from "@tanstack/react-query";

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
  closeBoard();
  activeWindowStore.getState().close("computer");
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
  it.each(["notices", "studios", "apply"] as const)("opens %s as notices without studio requests or controls", async (tab) => {
    const bulletin = createBulletinMock();
    server.use(...bulletin.handlers, ...createStudioMock().handlers);
    const world = createWorld({ now: () => 0 });
    const sent: string[] = [];
    world.connected(message => sent.push(message.body.case!));
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    // Simulate a remembered selection as well as calls to openBoard after mounting.
    activeWindowStore.getState().open({ kind: "board", tab });
    render(<QueryClientProvider client={client}><WorldProvider world={world}><BoardWindow /></WorldProvider></QueryClientProvider>);
    await screen.findByRole("button", { name: /처음 오셨나요/ });
    for (const requested of ["studios", "apply"] as const) {
      act(() => openBoard(requested));
      expect(screen.getAllByRole("tab").map(node => node.textContent)).toEqual([t("board.notices")]);
      expect(screen.getByRole("tab").getAttribute("aria-selected")).toBe("true");
    }
    await waitFor(() => expect(bulletin.calls).toContain("seen"));
    expect(bulletin.calls).toContain("list");
    expect(requests).not.toContain("GET /api/me/studio");
    expect(sent).not.toContain("listFloors");
    expect(screen.queryByRole("button", { name: t("studio.apply.submit") })).toBeNull();
    expect(screen.queryByLabelText(t("studio.apply.name"))).toBeNull();
  });

  it("does not open the studio computer", () => {
    act(() => openComputer());
    expect(activeWindowStore.getState().active?.kind).not.toBe("computer");
  });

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
