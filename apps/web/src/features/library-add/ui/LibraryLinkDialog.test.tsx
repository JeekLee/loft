// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import type { LoadSoundCloudPreviewApi } from "@/shared/lib/soundcloud";
import { LibraryLinkDialog } from "./LibraryLinkDialog";
const server = setupServer(); beforeAll(() => server.listen({ onUnhandledRequest: "error" })); afterEach(() => { cleanup(); server.resetHandlers(); }); afterAll(() => server.close());
const api = (snippet = false): LoadSoundCloudPreviewApi => async () => ({ Widget: Object.assign(() => ({ bind(event: string, cb: () => void) { if (event === "READY") queueMicrotask(cb); }, unbind() {}, pause() {}, getDuration(cb: (ms: number) => void) { cb(252000); }, getCurrentSound(cb: (sound: { policy: string }) => void) { cb({ policy: snippet ? "SNIP" : "ALLOW" }); } }), { Events: { READY: "READY", ERROR: "ERROR" } }) });
function setup(snippet = false, duplicate = false) {
  const library = createLibraryMock({ folders: [{ id: "f", parentId: null, name: "로파이", createdAt: "" }] });
  if (duplicate) library.state.items.push({ id: "old", source: "SOUNDCLOUD", uploadId: null, trackId: "1", url: "https://soundcloud.com/forss/flickermood", title: "Flickermood", artist: "Forss", durationMs: 252000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "" });
  server.use(...library.handlers); const saved = vi.fn(); const close = vi.fn();
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><LibraryLinkDialog folderId={library.state.folders[0]!.id} loadApi={api(snippet)} onClose={close} onSaved={saved} /></QueryClientProvider>);
  return { library, saved, close };
}
it("accepts share text and short links, preselects the open folder and saves measured duration", async () => {
  const { library, saved } = setup();
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "Listen to Flickermood by Forss https://on.soundcloud.com/abc123" } });
  const button = screen.getByRole("button", { name: t("library.save", { count: 1 }) });
  await waitFor(() => expect((button as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(button); await waitFor(() => expect(saved).toHaveBeenCalled());
  expect(library.state.items[0]?.folderIds).toEqual(["f"]); expect(library.state.items[0]?.durationMs).toBe(252000);
});
it("refuses a snippet before saving", async () => {
  const { library } = setup(true);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "https://soundcloud.com/forss/flickermood" } });
  await screen.findByText(t("playback.soundcloud.snippetRejected"));
  expect((screen.getByRole("button", { name: t("library.save", { count: 1 }) }) as HTMLButtonElement).disabled).toBe(true);
  expect(library.state.items).toHaveLength(0);
});
it("reports duplicate save as added folders and retains one item", async () => {
  const { library, saved } = setup(false, true);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "https://soundcloud.com/forss/flickermood" } });
  const button = screen.getByRole("button", { name: t("library.save", { count: 1 }) });
  await waitFor(() => expect((button as HTMLButtonElement).disabled).toBe(false)); fireEvent.click(button);
  await waitFor(() => expect(saved).toHaveBeenCalledWith(t("library.duplicate")));
  expect(library.state.items).toHaveLength(1); expect(library.state.items[0]?.folderIds).toEqual(["f"]);
});
it("extracts a URL from the intact multiline clipboard before single-line inputs remove separators", async () => {
  const { saved } = setup();
  fireEvent.paste(screen.getByRole("textbox"), { clipboardData: { getData: () => "Listen to Flickermood by Forss\nhttps://on.soundcloud.com/abc123" } });
  const button = screen.getByRole("button", { name: t("library.save", { count: 1 }) });
  await waitFor(() => expect((button as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(button); await waitFor(() => expect(saved).toHaveBeenCalled());
});

it("waits for folder creation AND its refresh before submitting the newly selected id", async () => {
  const { library } = setup(); fireEvent.change(screen.getByRole("textbox"), { target: { value: "https://soundcloud.com/forss/flickermood" } }); await waitFor(() => expect((screen.getByRole("button", { name: t("library.save", { count: 1 }) }) as HTMLButtonElement).disabled).toBe(false));
  let releaseCreate!: () => void, releaseRefresh!: () => void;
  const createGate = new Promise<void>(r => { releaseCreate = r; });
  const refreshGate = new Promise<void>(r => { releaseRefresh = r; });
  let started = false, refreshing = false; const submitted: { folderIds: string[] }[] = [];
  const folder = { id: "delayed", name: "새 지연 폴더", parentId: null, createdAt: "" };
  server.use(http.post("/api/library/folders", async () => { started = true; await createGate; library.state.folders.push(folder); return HttpResponse.json(folder, { status: 201 }); }),
    http.get("/api/library", async () => { refreshing = true; await refreshGate; return HttpResponse.json(library.state); }),
    http.post("/api/library/items/soundcloud", async ({ request }) => { submitted.push(await request.json() as { folderIds: string[] }); return HttpResponse.json({ id: "saved", title: "Flickermood" }); }));
  fireEvent.click(screen.getByRole("button", { name: "+ 새 폴더" }));
  fireEvent.change(screen.getByLabelText("폴더 이름"), { target: { value: folder.name } }); fireEvent.click(screen.getByRole("button", { name: "만들기" }));
  await waitFor(() => expect(started).toBe(true));
  const save = screen.getByRole("button", { name: /가방에 담기 ·/ });
  try {
    fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
    releaseCreate(); await waitFor(() => expect(refreshing).toBe(true)); fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
  } finally { releaseCreate(); releaseRefresh(); }
  const selected = await screen.findByRole("checkbox", { name: folder.name }); await waitFor(() => expect((selected as HTMLInputElement).checked).toBe(true));
  await waitFor(() => expect((save as HTMLButtonElement).disabled).toBe(false)); fireEvent.click(save);
  await waitFor(() => expect(submitted).toHaveLength(1)); expect(submitted[0]!.folderIds).toContain(folder.id);
});

it("has one dismiss action and still closes with Escape and backdrop", () => {
  const { close } = setup();
  expect(screen.getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(close).toHaveBeenCalledTimes(1);
  fireEvent.mouseDown(screen.getByTestId("modal-backdrop"));
  expect(close).toHaveBeenCalledTimes(2);
});
