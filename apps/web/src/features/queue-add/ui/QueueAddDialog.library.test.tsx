// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createLibraryMock } from "@/shared/api/mocks";
import { libraryQueryKey, type LibraryItem } from "@/entities/library";
import { t } from "@/shared/lib/i18n";
import { createPerform, PerformProvider } from "@/entities/perform";
import { stubChromiumCapabilities } from "@/shared/lib/browser-support.fixture";
import { QueueAddDialog } from "./QueueAddDialog";
vi.mock("@/shared/config/features", () => ({ features: { studioPlaylist: false, bagLibrary: true, perform: true } }));
const STUDIO = "public-1";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
const item = (id: string, extra: Partial<LibraryItem> = {}): LibraryItem => ({ id, source: "SOUNDCLOUD", uploadId: null, trackId: id, url: `https://soundcloud.com/a/${id}`, title: id, artist: "Artist", durationMs: 120000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07", ...extra });
function setup(items = [item("Song"), item("Dead", { playable: false })], perform = createPerform({ getLatency: () => 120, open: async () => true })) {
  const mock = createLibraryMock({ items, folders: [{ id: "f", name: "Folder", parentId: null, createdAt: "2026-11-07" }] });
  server.use(...mock.handlers);
  const onClose = vi.fn();
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<MemoryRouter><QueryClientProvider client={client}><PerformProvider perform={perform}><QueueAddDialog studioId={STUDIO} onClose={onClose} /></PerformProvider></QueryClientProvider></MemoryRouter>);
  return { onClose, mock, client };
}
it("with studioPlaylist off, defaults to bag, supports arrow tabs and retains success across tab switches", async () => {
  const { onClose } = setup();
  const bag = screen.getByRole("tab", { name: "가방에서" });
  expect(bag.getAttribute("aria-selected")).toBe("true");
  const row = (await screen.findByText("Song")).closest("li")!;
  fireEvent.click(within(row).getByRole("button", { name: /넣기/ }));
  await within(row).findByText("✓ 넣었어요");
  expect(within(row).getByRole("button").hasAttribute("disabled")).toBe(true);
  expect(onClose).not.toHaveBeenCalled();
  fireEvent.keyDown(bag, { key: "ArrowRight" });
  expect(document.activeElement).toBe(screen.getByRole("tab", { name: "링크로" }));
  fireEvent.keyDown(document.activeElement!, { key: "ArrowRight" });
  expect(screen.getByText("✓ 넣었어요")).toBeTruthy();
});
it("navigates folders, searches the whole bag, disables unplayable rows", async () => {
  setup(); await screen.findByText("Song");
  expect(within(screen.getByText("Dead").closest("li")!).getByRole("button").hasAttribute("disabled")).toBe(true);
  fireEvent.click(screen.getByRole("treeitem", { name: /Folder/ }));
  expect(screen.queryByText("Song")).toBeNull();
  fireEvent.change(screen.getByRole("searchbox"), { target: { value: "Song" } });
  expect(screen.getByText("Song")).toBeTruthy();
});
it.each([["PLY-004", "playback.error.queueFull"], ["PLY-006", "playback.error.forbidden"], ["LIB-009", "library.error.LIB-009"], ["PLY-014", "playback.soundcloud.invalid"]] as const)("shows %s below the failed row", async (code, key) => {
  const { mock } = setup();
  server.use(http.post("*/api/library/items/:id/enqueue", () => {
    if (code === "PLY-014" || code === "LIB-009") mock.state.items.find(entry => entry.id === "Song")!.playable = false;
    return HttpResponse.json({ code }, { status: 409 });
  }));
  const row = (await screen.findByText("Song")).closest("li")!;
  fireEvent.click(within(row).getByRole("button"));
  expect((await within(row).findByRole("alert")).textContent).toBe(t(key));
  if (code === "PLY-014") await waitFor(() => expect(within(row).getByRole("button").hasAttribute("disabled")).toBe(true));
});

it("sends perform for a plain mp3 using the shared calibrated controls", async () => {
  stubChromiumCapabilities();
  let body: unknown;
  setup([item("Plain", { source: "UPLOAD", uploadId: "u" })]);
  server.use(http.post("*/api/library/items/:id/enqueue", async ({ request }) => { body = await request.json(); return HttpResponse.json({ id: "q" }, { status: 201 }); }));
  fireEvent.click(await screen.findByRole("checkbox"));
  fireEvent.click(screen.getByRole("button", { name: "Plain 넣기" }));
  await screen.findByText("✓ 넣었어요");
  expect(body).toEqual({ studioId: "public-1", perform: true });
});
it("uses phone drill-down instead of a tree", async () => {
  vi.stubGlobal("matchMedia", (query: string) => ({ matches: query.includes("max-width"), addEventListener() {}, removeEventListener() {} }));
  setup();
  fireEvent.click(await screen.findByRole("button", { name: /Folder.*곡/ }));
  expect(screen.queryByRole("tree")).toBeNull();
  expect(screen.queryByText("Song")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: t("library.up") }));
  expect(screen.getByText("Song")).toBeTruthy();
  vi.unstubAllGlobals();
});
it("disables only the pending row and prevents duplicate requests", async () => {
  setup(); let release!: () => void; let count = 0;
  server.use(http.post("*/api/library/items/:id/enqueue", async () => { count++; await new Promise<void>(resolve => { release = resolve; }); return HttpResponse.json({ id: "q" }, { status: 201 }); }));
  const button = await screen.findByRole("button", { name: "Song 넣기" });
  fireEvent.click(button); fireEvent.click(button);
  await waitFor(() => expect(count).toBe(1));
  expect(button.hasAttribute("disabled")).toBe(true);
  release(); await screen.findByText("✓ 넣었어요");
});
it("uses the upload snapshot's signed cover URL for mp3 artwork", async () => {
  server.use(http.get("*/api/me/uploads", () => HttpResponse.json({ items: [{ id: "u", coverUrl: "https://store.test/signed-cover.png" }], usedBytes: 0, limitBytes: 200000000 })));
  setup([item("Covered mp3", { source: "UPLOAD", uploadId: "u", hasCover: true })]);
  await screen.findByText("Covered mp3");
  await waitFor(() => expect(screen.getByText("Covered mp3").closest("li")!.querySelector("img")?.getAttribute("src")).toBe("https://store.test/signed-cover.png"));
});

it.each(["PLY-014", "LIB-009"])("allows a restored snapshot to recover from %s without reopening", async code => {
  const { mock, client, onClose } = setup([item("Restored song")]);
  const button = await screen.findByRole("button", { name: "Restored song 넣기" });
  mock.state.items[0]!.playable = false;
  mock.failNext(409, code);
  fireEvent.click(button);
  const row = screen.getByText("Restored song").closest("li")!;
  const error = await within(row).findByRole("alert");
  const errorText = error.textContent;
  await waitFor(() => expect(button.hasAttribute("disabled")).toBe(true));
  expect(within(row).getByText(t("library.unplayable"))).toBeTruthy();

  mock.state.items[0]!.playable = true;
  await act(async () => { await client.invalidateQueries({ queryKey: libraryQueryKey }); });
  await waitFor(() => expect(button.hasAttribute("disabled")).toBe(false));
  expect(within(row).queryByText(t("library.unplayable"))).toBeNull();
  expect(within(row).getByRole("alert").textContent).toBe(errorText);
  fireEvent.click(button);
  await within(row).findByText(t("playback.add.bagDone"));
  expect(within(row).queryByRole("alert")).toBeNull();
  expect(button.hasAttribute("disabled")).toBe(true);
  expect(onClose).not.toHaveBeenCalled();
});

it("enqueues SoundCloud normally when no upload is selected for perform", async () => {
  stubChromiumCapabilities();
  let body: unknown;
  setup([item("Link")]);
  server.use(http.post("*/api/library/items/:id/enqueue", async ({ request }) => {
    body = await request.json();
    return HttpResponse.json({ id: "q" }, { status: 201 });
  }));
  const row = (await screen.findByText("Link")).closest("li")!;
  expect(within(row).queryByRole("checkbox")).toBeNull();
  fireEvent.click(within(row).getByRole("button", { name: "Link 넣기" }));
  await screen.findByText("✓ 넣었어요");
  expect(body).toEqual({ studioId: STUDIO });
});
