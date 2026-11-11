// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock } from "@/shared/api/mocks";
import { playlistQueryKey } from "@/shared/api/playback";
import type { LibraryItem } from "@/entities/library";
import { BagMultiSelect } from "./BagMultiSelect";
const snapshot = vi.hoisted(() => ({ current: null as import("@/entities/playback").PlaybackState | null }));
vi.mock("@/shared/config/features", () => ({ features: { perform: false } }));
vi.mock("@/entities/playback", async importOriginal => ({ ...await importOriginal<typeof import("@/entities/playback")>(), usePlaybackState: () => snapshot.current }));
const STUDIO = "public-1";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); snapshot.current = null; });
afterAll(() => server.close());
const item = (id: string): LibraryItem => ({ id, source: "SOUNDCLOUD", uploadId: null, trackId: id, url: `https://soundcloud.com/a/${id}`, title: id, artist: "Artist", durationMs: 120000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" });
const queued = { itemId: "q", id: "q", source: "SOUNDCLOUD" as const, sourceRef: "A", title: "A", durationMs: 120000, thumbnailUrl: null, addedBy: { userId: "me", name: "Me" }, perform: false, hasCover: false };
const state = (version: bigint, present: boolean) => ({ channelId: `studio:${STUDIO}`, version, upcoming: present ? [queued] : [], nowPlaying: null, listenerDelayMs: 0 });
function setup(target: "QUEUE" | "PLAYLIST") {
  server.use(...createLibraryMock({ items: [item("A"), item("B")] }).handlers, http.post("*/api/library/items/enqueue-batch", () => HttpResponse.json({ added: [{ itemId: "A", queued }], skipped: [{ itemId: "B", reason: "QUEUE_FULL", code: "PLY-004" }] })));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const onClose = vi.fn();
  const view = () => <MemoryRouter><QueryClientProvider client={client}><BagMultiSelect studioId={STUDIO} target={target} onClose={onClose} /></QueryClientProvider></MemoryRouter>;
  const rendered = render(view());
  return { client, onClose, update: () => rendered.rerender(view()) };
}
async function add() {
  fireEvent.click(await screen.findByRole("checkbox", { name: "A" }));
  fireEvent.click(screen.getByRole("checkbox", { name: "B" }));
  fireEvent.click(screen.getByRole("button", { name: "2곡 넣기" }));
  await waitFor(() => expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(true));
}
it("uses current queue membership after acknowledgement, including later removal", async () => {
  snapshot.current = state(1n, false);
  const { update, onClose } = setup("QUEUE");
  await add();
  snapshot.current = state(2n, true); update();
  expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(true);
  const row = screen.getByRole("checkbox", { name: "A" }).closest("li")!;
  expect(within(row).getByRole("link").getAttribute("href")).toBe(item("A").url);
  snapshot.current = state(3n, false); update();
  await waitFor(() => expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(false));
  fireEvent.click(screen.getByRole("checkbox", { name: "A" }));
  expect((screen.getByRole("checkbox", { name: "B" }) as HTMLInputElement).checked).toBe(true);
  expect(screen.getByRole("button", { name: "2곡 넣기" })).toBeTruthy();
  expect(onClose).not.toHaveBeenCalled();
});
it("uses refreshed playlist membership after acknowledgement, including later removal", async () => {
  let present = false;
  let gets = 0;
  server.use(http.get("*/api/studios/:id/playlist", () => { gets++; return HttpResponse.json({ studioId: STUDIO, items: present ? [queued] : [], max: 50, nowPlayingItemId: null }); }));
  const { client, onClose } = setup("PLAYLIST");
  await waitFor(() => expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(false));
  present = true;
  await add();
  await waitFor(() => expect(gets).toBe(2));
  await waitFor(() => expect(client.getQueryState(playlistQueryKey(STUDIO))?.fetchStatus).toBe("idle"));
  expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(true);
  present = false;
  await act(async () => { await client.invalidateQueries({ queryKey: playlistQueryKey(STUDIO) }); });
  await waitFor(() => expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(false));
  expect(onClose).not.toHaveBeenCalled();
});
it("expires the queue overlay even when the next authoritative state already omits the added song", async () => {
  snapshot.current = state(1n, false);
  const { update } = setup("QUEUE");
  await add();
  snapshot.current = state(2n, false); update();
  await waitFor(() => expect(screen.getByRole("checkbox", { name: "A" }).hasAttribute("disabled")).toBe(false));
});
