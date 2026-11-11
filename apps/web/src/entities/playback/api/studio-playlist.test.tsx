// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createStore } from "zustand/vanilla";
import { createStudioPlaylistMock } from "@/shared/api/mocks";
import { PlaybackProvider } from "../ui/playback-context";
import type { PlaybackSession, PlaybackStoreState } from "../model/playback-session";
import { useStudioPlaylist } from "./studio-playlist";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { cleanup(); server.resetHandlers(); });
const EMPTY = "empty";
function Read() { const { data } = useStudioPlaylist("s"); return <p>{data?.nowPlayingItemId ?? EMPTY}</p>; }
it("refreshes the playlist on a new version of its own channel", async () => {
  const mock = createStudioPlaylistMock(); server.use(...mock.handlers);
  const state = { channelId: "studio:s", version: 1n, nowPlaying: null, upcoming: [], listenerDelayMs: 0 };
  const store = createStore<PlaybackStoreState>(() => ({ channelId: "studio:s", state, presentedNowPlaying: null, player: "idle", volume: 0.8, hallVolume: 0.3, hallMuted: false, preciseFallback: false, alignmentAvailable: false }));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><PlaybackProvider playback={{ store, mountSoundCloud() {} } as unknown as PlaybackSession}><Read /></PlaybackProvider></QueryClientProvider>);
  await waitFor(() => expect(client.isFetching()).toBe(0));
  mock.get("s").nowPlayingItemId = "next";
  act(() => store.setState({ state: { ...state, version: 2n } }));
  expect(await screen.findByText("next")).toBeTruthy();
});
