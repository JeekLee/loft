// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock, createUploadMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { LibrarySongs } from "./LibrarySongs";
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => "desktop" }));
const server = setupServer(); beforeAll(() => server.listen({ onUnhandledRequest: "error" })); afterEach(() => { cleanup(); server.resetHandlers(); }); afterAll(() => server.close());
function setup() {
  const uploads = createUploadMock();
  const library = createLibraryMock({ folders: [{ id: "f", name: "로파이", parentId: null, createdAt: "" }], items: [{ id: "s", source: "SOUNDCLOUD", uploadId: null, trackId: "1", url: "https://soundcloud.com/forss/flickermood", title: "Flickermood", artist: "Forss", durationMs: 252000, artworkUrl: null, hasCover: false, lyricsKind: "NONE", playable: true, folderIds: ["f"], folderAddedAt: { f: "2026-11-07" }, addedAt: "2026-11-07" }] });
  server.use(...library.handlers, ...uploads.handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><LibrarySongs /></QueryClientProvider>);
  return library;
}
it("shows add menu, attribution and bag deletion only in 전체 곡, with no queue action", async () => {
  setup(); await screen.findAllByText("Flickermood");
  expect(screen.getByRole("button", { name: t("library.deleteItem") })).toBeTruthy();
  expect(screen.queryByRole("button", { name: t("inventory.enqueue") })).toBeNull();
  expect(screen.getAllByRole("link").every(link => link.getAttribute("href") === "https://soundcloud.com/forss/flickermood")).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: t("library.add") }));
  expect(screen.getByRole("button", { name: t("library.addLink") })).toBeTruthy();
  expect(screen.getByRole("button", { name: /mp3 올리기/ })).toBeTruthy();
});
it("removes membership inside a folder while leaving the song in 전체 곡", async () => {
  const library = setup(); await screen.findAllByText("Flickermood");
  fireEvent.click(screen.getByRole("treeitem", { name: /로파이/ }));
  fireEvent.click(screen.getByRole("button", { name: t("library.removeFromFolder") }));
  await waitFor(() => expect(library.state.items[0]?.folderIds).toEqual([]));
  await waitFor(() => expect(screen.queryByText("Flickermood")).toBeNull());
  fireEvent.click(screen.getByRole("treeitem", { name: /전체 곡/ }));
  await screen.findAllByText("Flickermood");
  fireEvent.click(screen.getByRole("button", { name: t("library.deleteItem") }));
  const dialog = screen.getByRole("dialog", { name: t("library.deleteItem") });
  fireEvent.click(within(dialog).getByRole("button", { name: t("library.deleteItem") }));
  await waitFor(() => expect(library.state.items).toHaveLength(0));
});
it("retries failed folder attachment with the saved upload id without uploading another file", async () => {
  const library = setup(); await screen.findAllByText("Flickermood");
  let uploads = 0, libraryRefreshes = 0;
  const attached: string[] = [];
  let releaseFailure: () => void = () => {};
  const firstAttempt = new Promise<void>(resolve => { releaseFailure = resolve; });
  server.events.on("request:start", ({ request }) => {
    const path = new URL(request.url).pathname;
    if (request.method === "POST" && path === "/api/uploads") uploads++;
    if (request.method === "GET" && path === "/api/library") libraryRefreshes++;
  });
  server.use(http.post("/api/library/items/upload", async ({ request }) => {
    const body = await request.json() as { uploadId: string; folderIds: string[] };
    attached.push(body.uploadId);
    if (attached.length === 1) { await firstAttempt; return HttpResponse.json({ code: "LIB-001" }, { status: 404 }); }
    return HttpResponse.json({ ...library.state.items[0], id: "new-item", uploadId: body.uploadId });
  }));
  fireEvent.click(screen.getByRole("treeitem", { name: /로파이/u }));
  fireEvent.click(screen.getByRole("button", { name: t("library.add") }));
  fireEvent.click(screen.getByRole("button", { name: /mp3 올리기/u }));
  const form = screen.getByRole("form", { name: t("upload.form.title") });
  fireEvent.change(form.querySelector('input[type="file"]')!, { target: { files: [new File(["mp3"], "test.mp3", { type: "audio/mpeg" })] } });
  fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
  await waitFor(() => expect(attached).toHaveLength(1));
  expect(screen.queryByRole("form", { name: t("upload.form.title") })).toBeNull();
  expect(screen.queryByRole("button", { name: "폴더에 다시 담기" })).toBeNull();
  expect(screen.getByText(t("library.attachingUpload"))).toBeTruthy();
  releaseFailure();
  const retry = await screen.findByRole("button", { name: "폴더에 다시 담기" });
  expect(screen.queryByRole("form", { name: t("upload.form.title") })).toBeNull();
  expect(uploads).toBe(1);
  expect(libraryRefreshes).toBeGreaterThanOrEqual(1);
  fireEvent.click(retry);
  await waitFor(() => expect(attached).toHaveLength(2));
  expect(attached[1]).toBe(attached[0]);
  expect(uploads).toBe(1);
  await waitFor(() => expect(screen.queryByRole("dialog", { name: t("upload.open") })).toBeNull());
  await waitFor(() => expect(libraryRefreshes).toBeGreaterThanOrEqual(2));
});

it("uses the approved subtitle and current-folder count in the desktop toolbar", async () => {
  setup(); await screen.findAllByText("Flickermood");
  expect(screen.getByText("폴더에 곡을 모아 두고, 작업실에서 바로 큐에 넣으세요.")).toBeTruthy();
  expect(screen.getByText("전체 곡 · 1곡")).toBeTruthy();
  fireEvent.click(screen.getByRole("treeitem", { name: /로파이/u }));
  expect(screen.getByText("전체 곡 / 로파이 · 1곡")).toBeTruthy();
});
