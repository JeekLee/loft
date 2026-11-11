// @vitest-environment jsdom
import { StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, render, within } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";
import { MemoryRouter } from "react-router";
import { type PlaybackItem, type PlaybackState, PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { viewerQueryKey } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockViewers, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { NowPlaying } from "@/widgets/now-playing";
import { PlayQueue } from "@/widgets/play-queue";

const flags = vi.hoisted(() => ({ studioManagement: false, studioPlaylist: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
vi.mock("@/features/playback-player", () => ({ loadSoundCloudApi: () => new Promise(() => {}) }));
afterEach(cleanup);
const ME = mockViewers.onboarded();
const item = (id: string, title: string): PlaybackItem => ({ itemId: id, source: "UPLOAD", sourceRef: `up-${id}`, title, durationMs: 185000, thumbnailUrl: null, addedBy: { userId: ME.id, name: "루나" }, perform: false, hasCover: false });
function setup() {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(m.studioEntered({ studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1, ownerUserId: "", kind: StudioKind.PUBLIC }, seq: 1, selfUserId: ME.id, presences: [{ userId: ME.id, displayName: "루나", tag: "1234" }] }));
  const store = createStore<PlaybackStoreState>()(() => ({ preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null, channelId: "studio:public-1", state: { channelId: "studio:public-1", version: 1n, nowPlaying: null, upcoming: [], listenerDelayMs: 500 }, player: "idle", volume: 0.8, hallVolume: 0.3, hallMuted: false }));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  client.setQueryData(viewerQueryKey, ME);
  render(<MemoryRouter><QueryClientProvider client={client}><WorldProvider world={world}><PlaybackProvider playback={{ store, mountSoundCloud: vi.fn(), analyser: () => null } as unknown as PlaybackSession}><NowPlaying now={() => 0} /><PlayQueue /></PlaybackProvider></WorldProvider></QueryClientProvider></MemoryRouter>);
  return { store };
}

// Server transitions arrive before the delayed audible/visible occurrence switches.
it.each(["P→Q", "Q→P", "P→P"] as const)("keeps the mounted song and queue panel together through %s", handoff => {
  flags.studioPlaylist = true;
  const { store } = setup();
  const queue = item("q", "큐 다음 곡");
  const beforeSong = { item: item("p", "보이는 곡"), startedAtServerMs: 0, delayMs: 500, fromPlaylist: handoff !== "Q→P" };
  const afterSong = { item: handoff === "P→Q" ? queue : item("p2", "새 목록 곡"), startedAtServerMs: 2000, delayMs: 500, fromPlaylist: handoff !== "P→Q" };
  const before: PlaybackState = { ...store.getState().state!, nowPlaying: beforeSong, upcoming: handoff === "P→Q" ? [queue] : [], playlistSize: 6, playlistIndex: 2, playlistNext: [item("old-next", "이전 다음 목록")] };
  const after: PlaybackState = { ...before, version: 2n, nowPlaying: afterSong, upcoming: handoff === "Q→P" ? [queue] : [], playlistIndex: 3, playlistNext: [item("new-next", "새 다음 목록")] };
  act(() => store.setState({ state: before, presentedNowPlaying: beforeSong, presentedPlaylistState: before }));
  const beforeMode = handoff === "P→Q" ? "B" : handoff === "Q→P" ? "C" : "A";
  const afterMode = handoff === "P→Q" ? "C" : handoff === "Q→P" ? "B" : "A";
  const panel = document.querySelector("[data-play-queue]")! as HTMLElement;
  const lane = document.querySelector("[data-now-playing] [data-playlist-lane]")!;
  const assertMode = (mode: "A" | "B" | "C") => {
    expect(within(panel).getByText(t(`studioPlaylist.${mode}`))).toBeTruthy();
    expect(lane.textContent).toContain(t(mode === "C" ? "studioPlaylist.queue" : "studioPlaylist.title"));
    const add = within(panel).getByRole("button", { name: t("playback.queue.add") });
    expect(add.parentElement?.classList.contains("border-t")).toBe(mode !== "A");
  };
  assertMode(beforeMode);
  act(() => store.setState({ state: after }));
  assertMode(beforeMode);
  // List/mutations still use the authoritative upcoming queue during the tail.
  expect(within(panel).queryByRole("list", { name: t("playback.queue.listLabel") }) !== null).toBe(after.upcoming.length > 0);
  if (beforeMode === "A") {
    expect(within(panel).getByText("이전 다음 목록")).toBeTruthy();
    expect(within(panel).queryByText("새 다음 목록")).toBeNull();
  }
  act(() => store.setState({ presentedNowPlaying: afterSong, presentedPlaylistState: after }));
  assertMode(afterMode);
  if (afterMode === "A") {
    expect(within(panel).getByText("새 다음 목록")).toBeTruthy();
    expect(within(panel).queryByText("이전 다음 목록")).toBeNull();
  }
});

