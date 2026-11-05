// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { myStudioQueryKey } from "@/entities/studio";
import { setViewer } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockViewers, worldMessages } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { HomePage } from "./HomePage";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const flags = vi.hoisted(() => ({ uiV2: true, studios: true, voice: true, playback: false, perform: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
beforeEach(() => { flags.uiV2 = true; });
afterEach(cleanup);

const page = (name: string) => <p>{name}</p>;

function renderHome() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  setViewer(queryClient, mockViewers.onboarded({ name: "루나", tag: "0427" }));
  queryClient.setQueryData(myStudioQueryKey, { studio: null, application: null, notices: [] });
  const router = createMemoryRouter(
    [
      { path: "/", element: <HomePage /> },
      { path: "/settings", element: page("settings") },
    ],
    { initialEntries: ["/"] },
  );
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    worldMessages.snapshot({
      seq: 1,
      selfUserId: "u1",
      presences: [
        { userId: "u1", displayName: "루나", tag: "0427" },
        { userId: "u2", displayName: "솔", tag: "1111" },
      ],
    }),
  );
  render(
    <QueryClientProvider client={queryClient}>
      <WorldProvider world={world}>
        <RouterProvider router={router} />
      </WorldProvider>
    </QueryClientProvider>,
  );
  return router;
}

describe("HomePage", () => {
  it("shows the viewer name and gear in the floating HUD", () => {
    renderHome();

    const link = screen.getByRole("link", { name: t("settingsWindow.title") });
    expect(link.querySelector("svg")).toBeTruthy();
    expect(screen.getAllByText("루나")[0]).toBeTruthy();
    expect(document.querySelector("header")).toBeNull();
    expect(screen.getByText("#0427").className).toContain("text-primary");
  });

  it("opens /settings from the gear", () => {
    const router = renderHome();
    const link = screen.getByRole("link", { name: t("settingsWindow.title") });
    expect(link.getAttribute("href")).toBe("/settings");

    fireEvent.click(link);
    expect(router.state.location.pathname).toBe("/settings");
  });

  it("lays out the world: map slot, people panel, bubble input and emote bar; no tagline", () => {
    renderHome();

    expect(screen.getByRole("region", { name: t("world.map.region") }).hasAttribute("data-world-map-slot")).toBe(true);
    expect(screen.getByText(t("shell.floorLocation", { floor: 1 }))).toBeTruthy();
    expect(screen.getByRole("complementary", { name: t("shell.panelRegion") }).textContent).toContain("솔");
    expect(screen.getByRole("button", { name: t("world.bubble.open") })).toBeTruthy();
    expect(screen.getByRole("toolbar", { name: t("world.emote.bar") })).toBeTruthy();
    expect(screen.queryByText(/함께 떠들고/)).toBeNull();
  });

  it("has no temporary elevator button: the map opens the elevator at the elevator (W7)", () => {
    renderHome();
    expect(screen.getByRole("region", { name: t("world.map.region") }).querySelector("button")).toBeNull();
    expect(screen.getByText(t("world.map.loading"))).toBeTruthy();
  });
});


it("keeps the original header and name link when UI v2 is off", () => {
  flags.uiV2 = false;
  renderHome();
  expect(document.querySelector("header")).toBeTruthy();
  expect(screen.getByRole("link", { name: t("home.openSettings", { display: "루나#0427" }) }).textContent).toBe("루나#0427");
  expect(screen.queryByRole("toolbar", { name: t("shell.quickBar") })).toBeNull();
});
