// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, within, waitFor } from "@testing-library/react";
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
