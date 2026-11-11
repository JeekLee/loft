// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse, type HttpHandler } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock, createStudioPlaylistMock } from "@/shared/api/mocks";
import { playlistQueryKey } from "@/shared/api/playback";
import { t } from "@/shared/lib/i18n";
import { PlaylistAddDialog } from "./PlaylistAddDialog";
const flags = vi.hoisted(() => ({ studioPlaylist: true, bagLibrary: true, perform: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
const STUDIO = "public-1";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); flags.studioPlaylist = true; });
afterAll(() => server.close());
const Widget = Object.assign(() => ({ bind(event: string, cb: () => void) { if (event === "ready") queueMicrotask(cb); }, unbind() {}, pause() {}, getDuration(cb: (value: number) => void) { cb(120000); }, getCurrentSound(cb: (value: object) => void) { cb({ title: "Preview" }); } }), { Events: { READY: "ready", ERROR: "error" } });
function setup(mode: "owner" | "admin" = "owner", initialHandlers: HttpHandler[] = []) {
  const library = createLibraryMock();
  const playlist = createStudioPlaylistMock();
  server.use(...initialHandlers, ...library.handlers, ...playlist.handlers);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const onClose = vi.fn();
  render(<MemoryRouter><QueryClientProvider client={client}><PlaylistAddDialog studioId={STUDIO} mode={mode} onClose={onClose} loadSoundCloudApi={async () => ({ Widget })} /></QueryClientProvider></MemoryRouter>);
  return { client, onClose };
}
it.each(["owner", "admin"] as const)("posts a previewed link to the playlist and invalidates its query (%s)", async mode => {
  const { client, onClose } = setup(mode);
  const invalidate = vi.spyOn(client, "invalidateQueries");
  let posted: unknown;
  let resolved: string | null = null;
  server.use(http.get("*/api/studios/:id/playlist/soundcloud/resolve", ({ request }) => { resolved = new URL(request.url).searchParams.get("url"); return HttpResponse.json({ url: resolved, title: "Preview", artworkUrl: null }); }), http.post("*/api/studios/:id/playlist", async ({ request }) => { posted = await request.json(); return HttpResponse.json({ id: "added" }, { status: 201 }); }));
  expect(screen.queryByText(t("playback.add.newUpload"))).toBeNull();
  fireEvent.click(screen.getByRole("tab", { name: "링크로" }));
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "https://soundcloud.com/a/song" } });
  await screen.findByText("Preview");
  fireEvent.click(screen.getByRole("button", { name: t("playback.add.submit") }));
  await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  expect(resolved).toBe("https://soundcloud.com/a/song");
  expect(posted).toEqual({ source: "SOUNDCLOUD", url: resolved, durationMs: 120000 });
  expect(invalidate).toHaveBeenCalledWith({ queryKey: playlistQueryKey(STUDIO) });
});
it("does not mount the playlist dialog when its flag is off", () => { flags.studioPlaylist = false; setup(); expect(screen.queryByRole("dialog")).toBeNull(); });
it("dims a source already in the playlist and never exposes perform or upload", async () => {
  setup("admin", [http.get("*/api/library", () => HttpResponse.json({ folders: [], items: [{ id: "bag-id", source: "UPLOAD", uploadId: "upload-source", trackId: null, url: null, title: "Existing mp3", artist: null, durationMs: 120000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }] })), http.get("*/api/studios/:id/playlist", () => HttpResponse.json({ studioId: STUDIO, items: [{ id: "playlist-id", source: "UPLOAD", sourceRef: "upload-source" }], max: 50, nowPlayingItemId: null }))]);
  const pick = await screen.findByRole("checkbox", { name: "Existing mp3" });
  await screen.findByText("✓ 이미 들어 있어요");
  expect(pick.hasAttribute("disabled")).toBe(true);
  expect(screen.queryByRole("button", { name: "공연으로 넣기" })).toBeNull();
  expect(screen.queryByText(t("playback.add.newUpload"))).toBeNull();
});
