// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import type { PlaybackItem } from "@/entities/playback";
import { createLibraryMock } from "@/shared/api/mocks";
import { toastStore, clearToasts } from "@/shared/ui/toast";
import { SaveToBagButton } from "./SaveToBagButton";
const layout = vi.hoisted(() => ({ value: "desktop" }));
vi.mock("@/shared/lib/media", () => ({ usePhoneLayout: () => layout.value }));
const flags = vi.hoisted(() => ({ bagLibrary: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); clearToasts(); flags.bagLibrary = true; layout.value = "desktop"; });
afterAll(() => server.close());
const ME = "me";
const item: PlaybackItem = { itemId: "playing", source: "SOUNDCLOUD", sourceRef: "1", sourceUrl: "https://soundcloud.com/forss/flickermood", title: "Forss - Flickermood", durationMs: 252000, thumbnailUrl: null, addedBy: { userId: "other", name: "가람" }, perform: false, lyrics: "NONE", hasCover: false };
function setup(overrides: Partial<PlaybackItem> = {}) {
  const mock = createLibraryMock({ folders: [{ id: "a", name: "로파이", parentId: null, createdAt: "" }, { id: "b", name: "집중", parentId: null, createdAt: "" }] });
  server.use(...mock.handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><SaveToBagButton item={{ ...item, ...overrides }} currentUserId={ME} /></QueryClientProvider>);
  return mock;
}
it.each([false, true])("my upload including perform=%s is already in bag", perform => { setup({ source: "UPLOAD", addedBy: { userId: "me", name: "나" }, perform }); expect(screen.getByText("가방에 있음")).toBeTruthy(); expect(screen.queryByRole("button")).toBeNull(); });
it.each([false, true])("other upload including perform=%s cannot be saved", perform => { setup({ source: "UPLOAD", perform }); expect(screen.getByText("담을 수 없음")).toBeTruthy(); });
it("flag off renders nothing", () => { flags.bagLibrary = false; setup(); expect(screen.queryByRole("button")).toBeNull(); });
it("opens every time without preselection, closes with Escape/outside, and returns focus", async () => {
  setup(); const button = screen.getByRole("button", { name: "가방에 담기" }); button.focus(); fireEvent.click(button);
  await screen.findByRole("checkbox", { name: "로파이" }); expect((screen.getByRole("checkbox", { name: "전체 곡" }) as HTMLInputElement).checked).toBe(true);
  fireEvent.click(screen.getByRole("checkbox", { name: "로파이" })); fireEvent.keyDown(document, { key: "Escape" }); expect(screen.queryByRole("dialog")).toBeNull(); expect(document.activeElement).toBe(button);
  fireEvent.click(button); await screen.findByRole("checkbox", { name: "로파이" }); expect((screen.getByRole("checkbox", { name: "로파이" }) as HTMLInputElement).checked).toBe(false);
  fireEvent.mouseDown(screen.getByTestId("save-picker-backdrop")); expect(screen.queryByRole("dialog")).toBeNull(); expect(document.activeElement).toBe(button);
});
it.each([0, 1, 2])("saves URL/duration/folders and emits %s-folder toast with displayed title", async count => {
  const mock = setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" }));
  await screen.findByRole("checkbox", { name: "로파이" }); if (count) fireEvent.click(screen.getByRole("checkbox", { name: "로파이" })); if (count > 1) fireEvent.click(screen.getByRole("checkbox", { name: "집중" }));
  fireEvent.click(screen.getByRole("button", { name: "담기" }));
  const where = count === 0 ? "가방" : count === 1 ? "로파이" : "로파이 외 1개 폴더";
  await waitFor(() => expect(toastStore.getState().toasts[0]?.message).toBe(`'Flickermood'를 ${where}에 담았어요`));
  expect(mock.state.items[0]?.url).toBe(item.sourceUrl); expect(mock.state.items[0]?.durationMs).toBe(item.durationMs); expect(mock.state.items[0]?.folderIds).toEqual(count === 0 ? [] : count === 1 ? ["a"] : ["a", "b"]);
});
it("shows save error inline and keeps picker open", async () => {
  const mock = setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" })); await screen.findByRole("checkbox", { name: "로파이" }); mock.failNext(409, "LIB-007"); fireEvent.click(screen.getByRole("button", { name: "담기" })); expect(await screen.findByRole("alert")).toBeTruthy(); expect(screen.getByRole("dialog")).toBeTruthy();
});
it("duplicate save keeps one item and uses the same success toast", async () => {
  const mock = setup();
  for (let attempt = 0; attempt < 2; attempt++) {
    fireEvent.click(screen.getByRole("button", { name: "가방에 담기" }));
    await screen.findByRole("checkbox", { name: "로파이" }); fireEvent.click(screen.getByRole("button", { name: "담기" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(toastStore.getState().toasts[0]?.message).toBe("'Flickermood'를 가방에 담았어요");
  }
  expect(mock.state.items).toHaveLength(1);
});
it("creates and checks a folder inline before saving", async () => {
  const mock = setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" }));
  fireEvent.click(await screen.findByRole("button", { name: "+ 새 폴더" }));
  fireEvent.change(screen.getByLabelText("폴더 이름"), { target: { value: "새 폴더" } }); fireEvent.click(screen.getByRole("button", { name: "만들기" }));
  const checkbox = await screen.findByRole("checkbox", { name: "새 폴더" }); expect((checkbox as HTMLInputElement).checked).toBe(true);
  fireEvent.click(screen.getByRole("button", { name: "담기" })); await waitFor(() => expect(mock.state.items).toHaveLength(1));
  expect(mock.state.items[0]?.folderIds).toEqual([mock.state.folders.find(f => f.name === "새 폴더")!.id]);
});
it.each(["LIB-001", "LIB-010", "PLY-014", "PLY-015"])("keeps %s failure local and permits retry", async code => {
  const mock = setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" })); await screen.findByRole("checkbox", { name: "로파이" });
  mock.failNext(400, code); fireEvent.click(screen.getByRole("button", { name: "담기" })); await screen.findByRole("alert");
  expect(toastStore.getState().toasts).toHaveLength(0); fireEvent.click(screen.getByRole("button", { name: "담기" })); await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
});

it("waits for folder creation AND its refresh before submitting the newly selected id", async () => {
  const library = setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" })); await screen.findByRole("checkbox", { name: "로파이" });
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
  const save = screen.getByRole("button", { name: "담기" });
  try {
    fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
    releaseCreate(); await waitFor(() => expect(refreshing).toBe(true)); fireEvent.click(save); expect(submitted).toEqual([]); expect((save as HTMLButtonElement).disabled).toBe(true);
  } finally { releaseCreate(); releaseRefresh(); }
  const selected = await screen.findByRole("checkbox", { name: folder.name }); await waitFor(() => expect((selected as HTMLInputElement).checked).toBe(true));
  await waitFor(() => expect((save as HTMLButtonElement).disabled).toBe(false)); fireEvent.click(save);
  await waitFor(() => expect(submitted).toHaveLength(1)); expect(submitted[0]!.folderIds).toContain(folder.id);
});

it.each(["desktop", "phone"])("credits the canonical SoundCloud permalink inside the %s picker", async mode => {
  layout.value = mode; setup(); fireEvent.click(screen.getByRole("button", { name: "가방에 담기" }));
  const dialog = screen.getByRole("dialog");
  const link = dialog.querySelector("a[data-soundcloud-credit]");
  expect(link?.getAttribute("href")).toBe(item.sourceUrl);
  expect(link?.querySelector("[data-soundcloud-mark]")).toBeTruthy();
  expect(link?.getAttribute("target")).toBe("_blank");
  expect(link?.getAttribute("rel")).toBe("noopener noreferrer");
});
