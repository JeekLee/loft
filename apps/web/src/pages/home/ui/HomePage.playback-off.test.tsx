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
// The production build: VITE_FEATURE_PLAYBACK unset (ruling R16): the M4 studio panel exactly as before.
vi.mock("@/shared/config/features", () => ({ features: { studios: true, voice: true, playback: false, perform: false } }));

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

describe("HomePage right panel with playback off", () => {
  it("inside a studio: the M4 panel (one 사람 tab with the room's people), no now playing, no queue", () => {
    const { enterStudio } = renderHome();
    enterStudio();
    const tabs = screen.getAllByRole("tab");
    expect(tabs).toHaveLength(1);
    expect(tabs[0]?.textContent).toContain(t("world.people.tab"));
    expect(screen.getByRole("list", { name: t("world.people.listLabelStudio") })).toBeTruthy();
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
    expect(screen.queryByRole("button", { name: t("playback.queue.add") })).toBeNull();
    expect(panel().textContent).not.toContain(t("playback.queue.tab"));
  });
});
