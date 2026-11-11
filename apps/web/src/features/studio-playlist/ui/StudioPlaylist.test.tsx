// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { playlistQueryKey } from "@/shared/api/playback";
import { createStudioPlaylistMock } from "@/shared/api/mocks";
import { StudioPlaylistEditor, StudioPlaylistPreview } from "./StudioPlaylist";
const STUDIO_ID = "s";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { cleanup(); server.resetHandlers(); });
function setup(count: number, preview = false) {
  const mock = createStudioPlaylistMock();
  const data = mock.get("s");
  data.items = Array.from({ length: count }, (_, n) => ({ id: String(n), source: "UPLOAD", sourceRef: String(n), title: `song ${n}`, durationMs: 60000, thumbnailUrl: null, sourceUrl: null, addedBy: { userId: "me", name: "Artist" }, perform: false, hasCover: false }));
  data.nowPlayingItemId = "1";
  server.use(...mock.handlers);
  const add = vi.fn();
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}>{preview ? <StudioPlaylistPreview studioId={STUDIO_ID} /> : <StudioPlaylistEditor studioId={STUDIO_ID} onAdd={add} />}</QueryClientProvider>);
  return { mock, add, client };
}
it("numbers rows, marks current, disables ends, reorders and removes", async () => {
  const { mock } = setup(3);
  await screen.findByText("song 0");
  expect(screen.getByText("지금 재생 중")).toBeTruthy();
  expect((screen.getByRole("button", { name: "위로 song 0" }) as HTMLButtonElement).disabled).toBe(true);
  expect((screen.getByRole("button", { name: "아래로 song 2" }) as HTMLButtonElement).disabled).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: "아래로 song 0" }));
  await waitFor(() => expect(mock.get("s").items[1]?.id).toBe("0"));
  await waitFor(() => expect((screen.getByRole("button", { name: "위로 song 0" }) as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(screen.getByRole("button", { name: "빼기 song 0" }));
  await waitFor(() => expect(screen.queryByText("song 0")).toBeNull());
});
it("caps at 50 and opens add under the cap", async () => {
  setup(50);
  await screen.findByText("50곡 · 최대 50곡");
  expect((screen.getByRole("button", { name: "+ 곡 추가" }) as HTMLButtonElement).disabled).toBe(true);
});
it("opens the injected add dialog", async () => {
  const { add } = setup(1);
  fireEvent.click(await screen.findByRole("button", { name: "+ 곡 추가" }));
  expect(add).toHaveBeenCalledOnce();
});
it("guest shows only four rows and the remaining count", async () => {
  setup(6, true);
  await screen.findByText("외 2곡");
  expect(screen.getAllByRole("listitem")).toHaveLength(4);
  expect(screen.queryByRole("button")).toBeNull();
  expect(screen.getByText("지금 재생 중")).toBeTruthy();
});
it("guest hides an empty playlist", async () => {
  const { client } = setup(0, true);
  await waitFor(() => expect(client.getQueryState(playlistQueryKey(STUDIO_ID))?.status).toBe("success"));
  expect(client.getQueryData(playlistQueryKey(STUDIO_ID))).toMatchObject({ items: [] });
  expect(screen.queryByText("기본 재생목록")).toBeNull();
});
