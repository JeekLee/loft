// @vitest-environment jsdom
import { create, PerformStateSchema } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { createPerform, PerformProvider, PerformStatus } from "@/entities/perform";
import {
  PlaybackProvider,
  type PlaybackSession,
  type PlaybackStoreState,
  playbackMediaQueryKey,
} from "@/entities/playback";
import { createWorld, WorldProvider, type WorldPerson } from "@/entities/world";
import { t } from "@/shared/lib/i18n";

import { PerformLyrics, PerformTurnNotice } from "./PerformLyrics";

const flag = vi.hoisted(() => ({ perform: true }));
vi.mock("@/shared/config/features", () => ({ features: flag }));
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  flag.perform = true;
});
const SONG = "song";
const NOW = () => 1000;
function setup() {
  vi.useFakeTimers();
  const perform = createPerform();
  perform.setScope("room");
  perform.setPlaying("song");
  const stage = create(PerformStateSchema, {
    studioId: "room",
    itemId: "song",
    performerUserId: "me",
    version: 1n,
    talkbackEnabled: true,
    talkbackUserIds: ["b"],
  });
  perform.receive(stage);
  const enabled = vi.fn();
  perform.attach(() => {}, enabled);
  const world = createWorld({ now: NOW });
  world.store.setState({
    selfUserId: "me",
    people: { b: { name: "Luna" } as WorldPerson },
  });
  const store = createStore<PlaybackStoreState>()(
    () =>
      ({
        state: { nowPlaying: { startedAtServerMs: 1000 } },
      }) as PlaybackStoreState,
  );
  const client = new QueryClient();
  client.setQueryData(playbackMediaQueryKey("song"), {
    lyrics: "[00:03.00]First\n[00:04.00]Second\n[00:05.00]Third",
    lyricsKind: "LRC",
    expiresAt: 100000000,
  });
  let now = 1000;
  const view = render(
    <QueryClientProvider client={client}>
      <WorldProvider world={world}>
        <PlaybackProvider playback={{ store, mountSoundCloud: vi.fn() } as unknown as PlaybackSession}>
          <PerformProvider perform={perform}>
            <PerformTurnNotice />
            <PerformLyrics now={() => now} />
            <PerformStatus itemId={SONG} name={"Me"} />
          </PerformProvider>
        </PlaybackProvider>
      </WorldProvider>
    </QueryClientProvider>,
  );
  return {
    ...view,
    perform,
    enabled,
    stage,
    world,
    setTime: (value: number) => {
      now = value;
      act(() => vi.advanceTimersByTime(100));
    },
  };
}

describe("performer lyrics panel", () => {
  it("counts 3,2,1 then highlights current LRC line and shows next two, switch and holder", () => {
    const s = setup();
    expect(screen.getByText("3")).toBeTruthy();
    s.setTime(2000);
    expect(screen.getByText("2")).toBeTruthy();
    s.setTime(3000);
    expect(screen.getByText("1")).toBeTruthy();
    s.setTime(4000);
    expect(screen.getByText("First").className).toContain("text-3xl");
    expect(screen.getByText("Second")).toBeTruthy();
    expect(screen.getByText("Third")).toBeTruthy();
    expect(screen.getByText(t("perform.talkback.holder", { name: "Luna" }))).toBeTruthy();
    fireEvent.click(screen.getByRole("switch"));
    expect(s.enabled).toHaveBeenCalledWith(false);
    expect(screen.getByText(t("perform.status.singing", { name: "Me" }))).toBeTruthy();
  });
  it("shows a dismissible turn card and normal playback when stage is empty", () => {
    const s = setup();
    act(() => s.perform.store.setState({ turnItemId: "song" }));
    expect(screen.getByText(t("perform.turn"))).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: t("perform.dismiss") }));
    expect(screen.queryByText(t("perform.turn"))).toBeNull();
    act(() => s.perform.receive({ ...s.stage, version: 2n, itemId: "" }));
    expect(screen.queryByRole("region", { name: t("perform.lyrics.region") })).toBeNull();
    expect(screen.getByText(t("perform.status.normal"))).toBeTruthy();
  });
  it("hides all perform UI with the flag off", () => {
    flag.perform = false;
    const s = setup();
    act(() => s.perform.store.setState({ turnItemId: "song" }));
    expect(screen.queryByRole("region")).toBeNull();
    expect(screen.queryByText(t("perform.turn"))).toBeNull();
    expect(screen.queryByText(t("perform.status.singing", { name: "Me" }))).toBeNull();
  });
});
