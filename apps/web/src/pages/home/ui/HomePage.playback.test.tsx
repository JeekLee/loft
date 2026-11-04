// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { blocksQueryKey } from "@/entities/block";
import { myStudioQueryKey } from "@/entities/studio";
import { setViewer } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockViewers, worldMessages } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { HomePage } from "./HomePage";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
vi.mock("@/features/playback-player", () => ({ loadYouTubeApi: () => new Promise(() => {}) }));


afterEach(cleanup);

function renderHome() {
  const me = mockViewers.onboarded({ name: "루나", tag: "0427" });
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  setViewer(queryClient, me);
  queryClient.setQueryData(myStudioQueryKey, { studio: null, application: null, notices: [] });
  queryClient.setQueryData(blocksQueryKey, []);
  const router = createMemoryRouter([{ path: "/", element: <HomePage /> }], { initialEntries: ["/"] });
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    worldMessages.snapshot({ seq: 1, selfUserId: me.id, presences: [{ userId: me.id, displayName: "루나", tag: "0427" }] }),
  );
  render(
    <QueryClientProvider client={queryClient}>
      <WorldProvider world={world}>
        <RouterProvider router={router} />
      </WorldProvider>
    </QueryClientProvider>,
  );
  const enterStudio = () =>
    act(() =>
      world.receive(
        worldMessages.studioEntered({
          studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1 },
          seq: 1,
          selfUserId: me.id,
          presences: [{ userId: me.id, displayName: "루나", tag: "0427" }],
        }),
      ),
    );
  return { enterStudio };
}

const panel = () => screen.getByRole("complementary", { name: t("world.panel.label") });

describe("HomePage right panel with playback on (M5 P8)", () => {
  it("outside a studio: only the 사람 tab, no now playing", () => {
    renderHome();
    expect(screen.getAllByRole("tab").map((tab) => tab.textContent)).toEqual([
      `${t("world.people.tab")}${t("world.people.count", { count: 1 })}`,
    ]);
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
  });

  it("inside a studio: now playing on top and the 큐 / 사람 tabs", () => {
    const { enterStudio } = renderHome();
    enterStudio();
    expect(panel().querySelector("section")?.getAttribute("aria-label")).toBe(t("playback.nowPlaying.region"));
    expect(screen.getAllByRole("tab").map((tab) => tab.getAttribute("aria-selected"))).toEqual(["true", "false"]);
    expect(screen.getByRole("button", { name: t("playback.queue.add") })).toBeTruthy();
  });
});
