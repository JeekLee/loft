// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock } from "@/shared/api/mocks";
import type { LibraryItem } from "@/entities/library";
import { createPerform, PerformProvider } from "@/entities/perform";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";
import { QueueAddDialog } from "./QueueAddDialog";
const flags = vi.hoisted(() => ({ studioPlaylist: true, bagLibrary: true, perform: false }));
const snapshot = vi.hoisted(() => ({ current: null as import("@/entities/playback").PlaybackState | null }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
vi.mock("@/entities/playback", async importOriginal => ({ ...await importOriginal<typeof import("@/entities/playback")>(), usePlaybackState: () => snapshot.current }));
const STUDIO = "public-1";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); snapshot.current = null; flags.perform = false; });
afterAll(() => server.close());
const song = (id: string, folder: string, playable = true): LibraryItem => ({ id, source: "SOUNDCLOUD", uploadId: null, trackId: id, url: `https://soundcloud.com/a/${id}`, title: id, artist: "Artist", durationMs: 120000, artworkUrl: null, hasCover: false, playable, folderIds: [folder], folderAddedAt: {}, addedAt: "2026-11-07" });
function setup(items = [song("First", "a"), song("Second", "b"), song("Dead", "a", false)], calibration = { getLatency: () => 120 as number | null, open: async () => true }) {
  server.use(...createLibraryMock({ items, folders: ["a", "b"].map(id => ({ id, name: `Folder ${id}`, parentId: null, createdAt: "2026-11-07" })) }).handlers);
  const onClose = vi.fn();
  render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}><PerformProvider perform={createPerform(calibration)}><QueueAddDialog studioId={STUDIO} onClose={onClose} /></PerformProvider></QueryClientProvider></MemoryRouter>);
  return onClose;
}
it("keeps selection across folders and search and submits one ordered batch", async () => {
  const bodies: unknown[] = [];
  server.use(http.post("*/api/library/items/enqueue-batch", async ({ request }) => { bodies.push(await request.json()); return HttpResponse.json({ added: [{ itemId: "First" }, { itemId: "Second" }], skipped: [] }); }));
  const onClose = setup();
  fireEvent.click(await screen.findByRole("treeitem", { name: /Folder a/ }));
  fireEvent.click(screen.getByRole("checkbox", { name: "First" }));
  expect(screen.getByRole("checkbox", { name: "Dead" }).hasAttribute("disabled")).toBe(true);
  fireEvent.click(screen.getByRole("treeitem", { name: /Folder b/ }));
  fireEvent.click(screen.getByRole("checkbox", { name: "Second" }));
  fireEvent.change(screen.getByRole("searchbox"), { target: { value: "First" } });
  expect((screen.getByRole("checkbox", { name: "First" }) as HTMLInputElement).checked).toBe(true);
  expect(screen.getByText("2곡 골랐어요")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "2곡 넣기" }));
  await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  expect(bodies).toEqual([{ studioId: "public-1", target: "QUEUE", itemIds: ["First", "Second"] }]);
});
it("keeps skipped selections and reports the exact partial cap copy", async () => {
  setup();
  server.use(http.post("*/api/library/items/enqueue-batch", () => HttpResponse.json({ added: [{ itemId: "First" }], skipped: [{ itemId: "Second", reason: "QUEUE_FULL", code: "PLY-004" }] })));
  fireEvent.click(await screen.findByRole("checkbox", { name: "First" }));
  fireEvent.click(screen.getByRole("checkbox", { name: "Second" }));
  fireEvent.click(screen.getByRole("button", { name: "2곡 넣기" }));
  await screen.findByText("1곡만 넣었어요. 큐에는 한 사람당 5곡까지 넣을 수 있어요.");
  expect((screen.getByRole("checkbox", { name: "Second" }) as HTMLInputElement).checked).toBe(true);
  expect(screen.getByRole("checkbox", { name: "First" }).hasAttribute("disabled")).toBe(true);
  expect(screen.getByRole("button", { name: "1곡 넣기" })).toBeTruthy();
});
it("dims waiting and playing queue sources", async () => {
  const item = (ref: string) => ({ itemId: ref, source: "SOUNDCLOUD" as const, sourceRef: ref, title: ref, durationMs: 120000, thumbnailUrl: null, addedBy: { userId: "me", name: "Me" }, perform: false, hasCover: false });
  snapshot.current = { channelId: "studio:public-1", version: 1n, upcoming: [item("First")], nowPlaying: { item: item("Second"), startedAtServerMs: 0, delayMs: 0 }, listenerDelayMs: 0 };
  setup();
  expect((await screen.findByRole("checkbox", { name: "First" })).hasAttribute("disabled")).toBe(true);
  expect(screen.getByRole("checkbox", { name: "Second" }).hasAttribute("disabled")).toBe(true);
  expect(screen.getAllByText("✓ 이미 들어 있어요")).toHaveLength(2);
});
it("clears selection and submits perform through the calibrated single enqueue path", async () => {
  stubChromiumCapabilities(); flags.perform = true;
  let calibrated = false;
  const open = vi.fn(async () => { calibrated = true; return true; });
  const onClose = setup([{ ...song("My mp3", "a"), source: "UPLOAD", uploadId: "u" }], { getLatency: () => calibrated ? 120 : null, open });
  const bodies: unknown[] = [];
  server.use(http.post("*/api/library/items/:id/enqueue", async ({ request }) => { bodies.push(await request.json()); return HttpResponse.json({ id: "q" }, { status: 201 }); }));
  fireEvent.click(await screen.findByRole("checkbox", { name: "My mp3" }));
  fireEvent.click(screen.getByRole("button", { name: "선택 해제" }));
  expect(screen.getByRole("button", { name: "0곡 넣기" }).hasAttribute("disabled")).toBe(true);
  expect(screen.getAllByRole("checkbox")).toHaveLength(1);
  fireEvent.click(screen.getByRole("button", { name: "공연으로 넣기" }));
  await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  expect(open).toHaveBeenCalledOnce();
  expect(bodies).toEqual([{ studioId: STUDIO, perform: true }]);
});
it("allows the source playing from the playlist lane to be picked for the queue", async () => {
  snapshot.current = { channelId: "studio:public-1", version: 1n, upcoming: [], nowPlaying: Object.assign({ item: { itemId: "q", source: "SOUNDCLOUD" as const, sourceRef: "First", title: "First", durationMs: 120000, thumbnailUrl: null, addedBy: { userId: "me", name: "Me" }, perform: false, hasCover: false }, startedAtServerMs: 0, delayMs: 0 }, { fromPlaylist: true }), listenerDelayMs: 0 };
  setup();
  expect((await screen.findByRole("checkbox", { name: "First" })).hasAttribute("disabled")).toBe(false);
});
it("retains picks on a whole-request refusal and displays the existing error", async () => {
  const onClose = setup();
  server.use(http.post("*/api/library/items/enqueue-batch", () => HttpResponse.json({ code: "PLY-006" }, { status: 403 })));
  fireEvent.click(await screen.findByRole("checkbox", { name: "First" }));
  fireEvent.click(screen.getByRole("button", { name: "1곡 넣기" }));
  await screen.findByRole("alert");
  expect((screen.getByRole("checkbox", { name: "First" }) as HTMLInputElement).checked).toBe(true);
  expect(onClose).not.toHaveBeenCalled();
});
