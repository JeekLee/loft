// @vitest-environment jsdom
import { StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { friendsQueryKey } from "@/entities/friend";
import { blocksQueryKey } from "@/entities/block";
import { PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { viewerQueryKey } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockFriendsSnapshot, mockViewers, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { StudioPanel } from "./StudioPanel";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
vi.mock("@/features/playback-player", () => ({ loadSoundCloudApi: () => new Promise(() => {}) }));

const flags = vi.hoisted(() => ({ friends: false }));
vi.mock("@/shared/config/features", async (original) => {
  const module = await original<typeof import("@/shared/config/features")>();
  return { features: { ...module.features, get friends() { return flags.friends; } } };
});
afterEach(() => { cleanup(); flags.friends = false; });

function setup() {
  const me = mockViewers.onboarded();
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    m.studioEntered({
      studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1, kind: StudioKind.PUBLIC },
      seq: 1,
      selfUserId: me.id,
      presences: [
        { userId: me.id, displayName: "루나", tag: "1234" },
        { userId: "u9", displayName: "하늘", tag: "4444" },
      ],
    }),
  );
  const store = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null,
    channelId: "studio:public-1",
    state: null,
    player: "idle",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
  }));
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  queryClient.setQueryData(viewerQueryKey, me);
  queryClient.setQueryData(friendsQueryKey, mockFriendsSnapshot());
  queryClient.setQueryData(blocksQueryKey, []);
  render(
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <WorldProvider world={world}>
          <PlaybackProvider playback={{ store, mountSoundCloud: vi.fn() } as unknown as PlaybackSession}>
            <StudioPanel />
          </PlaybackProvider>
        </WorldProvider>
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

describe("StudioPanel (inside a studio, playback on)", () => {
  it("shows one idle message with the 큐 / 사람 tabs, 큐 selected first", () => {
    setup();
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
    expect(screen.getAllByText(t("playback.queue.empty"))).toHaveLength(1);
    const tabs = screen.getAllByRole("tab");
    expect(tabs.map((tab) => tab.getAttribute("aria-selected"))).toEqual(["true", "false"]);
    expect(tabs[0]?.textContent).toContain(t("playback.queue.tab"));
    expect(tabs[1]?.textContent).toContain(t("world.people.tab"));
    expect(tabs[1]?.textContent).toContain(t("world.people.count", { count: 2 }));
    expect(within(screen.getByRole("tabpanel")).getByText(t("playback.queue.empty"))).toBeTruthy();
  });

  it("사람 shows the room's people list (the same rows as outside), and arrow keys move between tabs", () => {
    setup();
    fireEvent.click(screen.getByRole("tab", { name: new RegExp(t("world.people.tab"), "u") }));
    const panel = screen.getByRole("tabpanel");
    expect(within(panel).getByRole("list", { name: t("world.people.listLabelStudio") }).textContent).toContain("하늘");
    fireEvent.keyDown(screen.getAllByRole("tab")[1]!, { key: "ArrowLeft" });
    expect(screen.getAllByRole("tab")[0]?.getAttribute("aria-selected")).toBe("true");
    expect(document.activeElement).toBe(screen.getAllByRole("tab")[0]);
  });
});

it("flag on adds the third friend tab and its accessible received-count badge", async () => {
  flags.friends = true;
  setup();
  expect(screen.getAllByRole("tab")).toHaveLength(3);
  expect(screen.getByLabelText("받은 친구 신청 2개").textContent).toBe("2");
});
it("flag off preserves the original two tabs and no friend badge", () => {
  setup();
  expect(screen.getAllByRole("tab")).toHaveLength(2);
  expect(screen.queryByRole("tab", { name: /친구/u })).toBeNull();
});
