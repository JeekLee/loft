// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock, createUploadMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { LibrarySongs } from "./LibrarySongs";
const layout = vi.hoisted(() => ({ phone: false }));
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => layout.phone ? "portrait" : "desktop" }));
const server = setupServer(); beforeAll(() => server.listen({ onUnhandledRequest: "error" })); afterEach(() => { cleanup(); server.resetHandlers(); layout.phone = false; }); afterAll(() => server.close());
function setup(withUpload = false) {
  const uploads = createUploadMock({ uploads: withUpload ? [{ id: "up", title: "Phone song" }] : [] });
  const library = createLibraryMock({ uploads: uploads.items, folders: [{ id: "f", name: "로파이", parentId: null, createdAt: "" }], items: [{ id: "s", source: "SOUNDCLOUD", uploadId: null, trackId: "1", url: "https://soundcloud.com/forss/flickermood", title: "Flickermood", artist: "Forss", durationMs: 252000, artworkUrl: null, hasCover: false, playable: true, folderIds: ["f"], folderAddedAt: { f: "2026-11-07" }, addedAt: "2026-11-07" }] });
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

it("waits for folder creation AND its refresh before submitting the newly selected id", async () => {
  const library = setup(); await screen.findAllByText("Flickermood"); fireEvent.click(screen.getByRole("button", { name: t("library.organize") }));
  let releaseCreate!: () => void, releaseRefresh!: () => void;
  const createGate = new Promise<void>(r => { releaseCreate = r; });
  const refreshGate = new Promise<void>(r => { releaseRefresh = r; });
  let started = false, refreshing = false; const submitted: { folderIds: string[] }[] = [];
  const folder = { id: "delayed", name: "새 지연 폴더", parentId: null, createdAt: "" };
  server.use(http.post("/api/library/folders", async () => { started = true; await createGate; library.state.folders.push(folder); return HttpResponse.json(folder, { status: 201 }); }),
    http.get("/api/library", async () => { refreshing = true; await refreshGate; return HttpResponse.json(library.state); }),
    http.put("/api/library/items/s/folders", async ({ request }) => { submitted.push(await request.json() as { folderIds: string[] }); return HttpResponse.json({ id: "saved", title: "Flickermood" }); }));
  fireEvent.click(within(screen.getByRole("dialog", { name: t("library.organize") })).getByRole("button", { name: "+ 새 폴더" }));
  fireEvent.change(screen.getByLabelText("폴더 이름"), { target: { value: folder.name } }); fireEvent.click(screen.getByRole("button", { name: "만들기" }));
  await waitFor(() => expect(started).toBe(true));
  const save = screen.getByRole("button", { name: t("library.apply") });
  try {
    fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
    releaseCreate(); await waitFor(() => expect(refreshing).toBe(true)); fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
  } finally { releaseCreate(); releaseRefresh(); }
  const selected = await screen.findByRole("checkbox", { name: folder.name }); await waitFor(() => expect((selected as HTMLInputElement).checked).toBe(true));
  await waitFor(() => expect((save as HTMLButtonElement).disabled).toBe(false)); fireEvent.click(save);
  await waitFor(() => expect(submitted).toHaveLength(1)); expect(submitted[0]!.folderIds).toContain(folder.id);
});

it("phone upload deletion has only cancel, and restores the shell close on return", async () => {
  layout.phone = true; setup(true);
  await screen.findByText("Phone song");
  fireEvent.click(screen.getByRole("button", { name: t("library.more", { title: "Phone song" }) }));
  expect(within(screen.getByRole("dialog")).getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: t("library.deleteItem") }));
  expect(within(screen.getByRole("dialog")).getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  expect(screen.queryByRole("button", { name: t("common.close") })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: t("upload.delete.cancel") }));
  expect(within(screen.getByRole("dialog")).getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  expect(screen.getByRole("button", { name: t("common.close") })).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: t("library.deleteItem") }));
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
});
