// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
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
  if (duplicate) library.state.items.push({ id: "old", source: "SOUNDCLOUD", uploadId: null, trackId: "1", url: "https://soundcloud.com/forss/flickermood", title: "Flickermood", artist: "Forss", durationMs: 252000, artworkUrl: null, hasCover: false, lyricsKind: "NONE", playable: true, folderIds: [], folderAddedAt: {}, addedAt: "" });
  server.use(...library.handlers); const saved = vi.fn();
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><LibraryLinkDialog folderId={library.state.folders[0]!.id} loadApi={api(snippet)} onClose={() => {}} onSaved={saved} /></QueryClientProvider>);
  return { library, saved };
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
