// @vitest-environment jsdom
import { QueryClient, QueryClientProvider, QueryObserver } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock, createUploadMock } from "@/shared/api/mocks";
import { libraryQueryKey, libraryQueryOptions } from "@/entities/library";
import { myUploadsQueryKey } from "@/entities/upload";
import { QueueAddDialog } from "@/features/queue-add";
import { UploadForm } from "@/features/my-uploads";
import { libraryApi } from "@/shared/api/library";
import { uploadsApi } from "@/shared/api/uploads";
import { t } from "@/shared/lib/i18n";
import { LibrarySongs } from "./LibrarySongs";
const flags = vi.hoisted(() => ({ bagLibrary: true, perform: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => "desktop", useTouchPrimary: () => false }));
const STUDIO = "public-1";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); vi.restoreAllMocks(); flags.bagLibrary = true; });
afterAll(() => server.close());
function setup() {
  const uploads = createUploadMock({ uploads: [{ id: "up", title: "Original", hasCover: true, coverUrl: "https://store.test/signed-old.png" }] });
  const library = createLibraryMock({ uploads: uploads.items });
  // Deliberately use the real server contract independently of the library fake.
  server.use(http.get("/api/library", () => {
    return HttpResponse.json({ ...library.state, items: uploads.items().map(u => ({ id: `item-${u.id}`, source: "UPLOAD", uploadId: u.id, trackId: null, url: null, title: u.title, artist: null, durationMs: u.durationMs, artworkUrl: null, hasCover: u.hasCover, lyricsKind: u.lyricsKind, playable: true, folderIds: [], folderAddedAt: {}, addedAt: u.createdAt })) });
  }), ...uploads.handlers);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  const view = render(<MemoryRouter><QueryClientProvider client={client}><LibrarySongs /><QueueAddDialog studioId={STUDIO} onClose={() => {}} /></QueryClientProvider></MemoryRouter>);
  return { uploads, library, client, ...view };
}
const bag = () => document.querySelector(".bag-library") as HTMLElement;
const queue = () => document.querySelector("[data-queue-bag-content]") as HTMLElement;
async function ready() { await waitFor(() => expect(within(bag()).getAllByText("Original")).toHaveLength(2)); await within(queue()).findByText("Original"); }
it("renders server-shaped upload covers in list/detail and replaces both from the refreshed signed snapshot", async () => {
  const { uploads, client } = setup(); await ready();
  await waitFor(() => expect(bag().querySelectorAll('img[src="https://store.test/signed-old.png"]')).toHaveLength(2));
  uploads.items()[0]!.coverUrl = "https://store.test/signed-replacement.png";
  await client.invalidateQueries({ queryKey: myUploadsQueryKey });
  await waitFor(() => expect(bag().querySelectorAll('img[src="https://store.test/signed-replacement.png"]')).toHaveLength(2));
  expect(bag().querySelector('img[src="https://store.test/signed-old.png"]')).toBeNull();
});
it("refreshes mounted bag and queue after PATCH commits but cover fails, then close", async () => {
  setup(); await ready();
  server.use(http.put("*/api/uploads/up/cover", () => HttpResponse.json({ code: "UPL-007" }, { status: 400 })));
  fireEvent.click(within(bag()).getByRole("button", { name: t("inventory.edit") }));
  const editor = screen.getByRole("dialog", { name: t("upload.editor.title", { title: "Original" }) });
  fireEvent.change(within(editor).getByLabelText(t("upload.form.songTitle")), { target: { value: "Committed title" } });
  fireEvent.change(within(editor).getByLabelText(t("upload.form.coverReplace")), { target: { files: [new File(["png"], "cover.png", { type: "image/png" })] } });
  fireEvent.submit(editor.querySelector("form")!);
  await within(editor).findByRole("alert");
  fireEvent.click(within(editor.querySelector("form")!).getByRole("button", { name: t("upload.editor.close") }));
  await waitFor(() => expect(within(bag()).getAllByText("Committed title")).toHaveLength(2));
  await within(queue()).findByText("Committed title");
  expect(within(queue()).queryByText("Original")).toBeNull();
});
it("refreshes both mounted observers after upload commit with a lost response", async () => {
  const { uploads } = setup(); await ready();
  vi.spyOn(uploadsApi, "create").mockImplementation(async () => { uploads.items().push({ ...uploads.items()[0]!, id: "committed", title: "Committed upload" }); throw new TypeError("Response lost after commit"); });
  fireEvent.click(within(bag()).getByRole("button", { name: t("library.add") }));
  fireEvent.click(within(bag()).getByRole("button", { name: /mp3 올리기/u }));
  const form = screen.getByRole("form", { name: t("upload.form.title") });
  fireEvent.change(form.querySelector('input[type="file"]')!, { target: { files: [new File(["mp3"], "test.mp3", { type: "audio/mpeg" })] } });
  fireEvent.submit(form);
  await within(form).findByRole("alert");
  await waitFor(() => expect(within(bag()).getAllByText("Committed upload")).toHaveLength(2));
  await within(queue()).findByText("Committed upload");
});
it("does not refresh even an active library observer when upload settles with the flag off", async () => {
  flags.bagLibrary = false;
  let reads = 0;
  const library = createLibraryMock();
  server.use(http.get("/api/library", () => { reads++; return HttpResponse.json(library.state); }));
  const client = new QueryClient();
  client.setQueryData(libraryQueryKey, library.state);
  const observer = new QueryObserver(client, { ...libraryQueryOptions(), staleTime: Infinity });
  const unsubscribe = observer.subscribe(() => {});
  vi.spyOn(uploadsApi, "create").mockRejectedValue(new TypeError("lost"));
  render(<QueryClientProvider client={client}><UploadForm onUploaded={() => {}} onCancel={() => {}} /></QueryClientProvider>);
  const form = screen.getByRole("form", { name: t("upload.form.title") });
  fireEvent.change(form.querySelector('input[type="file"]')!, { target: { files: [new File(["mp3"], "test.mp3", { type: "audio/mpeg" })] } });
  fireEvent.submit(form); await within(form).findByRole("alert");
  expect(reads).toBe(0); expect(client.getQueryState(libraryQueryKey)?.isInvalidated).toBe(false); unsubscribe();
});

it("keeps upload artwork null in the library mock even with a signed upload cover", async () => {
  const uploads = createUploadMock({ uploads: [{ hasCover: true, coverUrl: "https://store.test/signed.png" }] });
  const library = createLibraryMock({ uploads: uploads.items }); server.use(...library.handlers);
  const snapshot = await libraryApi.get();
  expect(snapshot.items[0]?.artworkUrl).toBeNull(); expect(snapshot.items[0]?.hasCover).toBe(true);
});
