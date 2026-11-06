// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { createPlaybackMock, createStudioMock, createUploadMock, type UploadMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { AdminPage } from "./AdminPage";

vi.mock("@/features/playback-player", () => ({
  loadSoundCloudApi: () => Promise.resolve({ Widget: Object.assign(() => ({
    bind(event: string, cb: () => void) { if (event === "ready") queueMicrotask(cb); }, unbind() {}, pause() {},
    getDuration(cb: (ms: number) => void) { cb(120000); },
    getCurrentSound(cb: (s: object) => void) { cb({ title: "Track" }); },
  }), { Events: { READY: "ready", ERROR: "error" } }) }),

}));

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

function setup(uploadOptions: UploadMockOptions = {}) {
  let now = 1_000_000;
  const uploads = createUploadMock(uploadOptions);
  const playback = createPlaybackMock({
    now: () => now,
    isAdmin: () => true,
    self: { userId: "admin", name: "관리자" },
    upload: (id) => uploads.items().find((u) => u.id === id),
  });
  server.use(...createStudioMock().handlers, ...uploads.handlers, ...playback.handlers);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <AdminPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return { playback, uploads, advance: (ms: number) => (now += ms) };
}

const openTab = (name: string) => fireEvent.click(screen.getByRole("tab", { name }));

describe("admin 공개 작업실 (playback on)", () => {
  it("shows public studios 1 and 2 with now playing and queue; skips and deletes any song", async () => {
    const { playback } = setup();
    playback.seed("studio:public-1", [
      { title: "지금 곡", addedBy: { userId: "a", name: "솔" } },
      { title: "둘째 곡", addedBy: { userId: "b", name: "별" } },
      { title: "셋째 곡", addedBy: { userId: "b", name: "별" } },
    ]);
    openTab(t("admin.tabs.public"));
    const card = await screen.findByRole("region", { name: "공개 작업실 1" });
    expect(screen.getByRole("region", { name: "공개 작업실 2" })).toBeTruthy();
    expect(await within(card).findByText("지금 곡")).toBeTruthy();
    expect(within(card).getByText("둘째 곡")).toBeTruthy();
    expect(await within(screen.getByRole("region", { name: "공개 작업실 2" })).findByText(t("admin.public.nothing"))).toBeTruthy();

    fireEvent.click(within(card).getByRole("button", { name: t("admin.public.skipLabel", { title: "지금 곡" }) }));
    expect(await within(card).findByText(t("admin.public.skipped", { title: "지금 곡" }))).toBeTruthy();
    await waitFor(() => expect(within(card).queryByText("지금 곡")).toBeNull());
    expect(playback.dto("studio:public-1").nowPlaying?.item.title).toBe("둘째 곡");

    fireEvent.click(await within(card).findByRole("button", { name: t("admin.public.removeLabel", { title: "셋째 곡" }) }));
    expect(await within(card).findByText(t("admin.public.removed", { title: "셋째 곡" }))).toBeTruthy();
    expect(playback.dto("studio:public-1").upcoming).toEqual([]);
  });

  it("sets a public studio's D", async () => {
    const { playback } = setup();
    openTab(t("admin.tabs.public"));
    const card = await screen.findByRole("region", { name: "공개 작업실 2" });
    const slider = await within(card).findByRole("slider", { name: t("settings.studio.delay.label") });
    fireEvent.change(slider, { target: { value: "1000" } });
    fireEvent.click(within(card).getByRole("button", { name: t("settings.studio.delay.save") }));
    expect(
      await within(card).findByText(t("admin.public.delaySaved", { name: "공개 작업실 2", seconds: "1" })),
    ).toBeTruthy();
    expect(playback.dto("studio:public-2").listenerDelayMs).toBe(1000);
    // One announcement (the card's), not the field's too (review M4).
    expect(within(card).queryByText(t("settings.studio.delay.saved", { seconds: "1" }))).toBeNull();
  });

  it("shows a refused skip (PLY-007: the song already changed)", async () => {
    const { playback, advance } = setup();
    playback.seed("studio:public-1", [{ title: "짧은 곡", durationMs: 1000 }]);
    openTab(t("admin.tabs.public"));
    const card = await screen.findByRole("region", { name: "공개 작업실 1" });
    const skip = await within(card).findByRole("button", { name: t("admin.public.skipLabel", { title: "짧은 곡" }) });
    advance(10_000);
    fireEvent.click(skip);
    expect((await within(card).findByRole("alert")).textContent).toBe(t("playback.error.gone"));
  });
});

describe("admin 1층 플레이리스트 (playback on)", () => {
  it.each(["Listen to 산책 by 최강성윤 on #SoundCloud\nhttps://soundcloud.com/a/b", "Listen to 산책\r\nhttps://soundcloud.com/a/b\r\n뒤의 설명", "산책 https://soundcloud.com/a/b.,;:!?)]}>\"'，。；：！？）］｝＞＂＇", "https://example.com/first 산책 https://soundcloud.com/a/b"])("adds SoundCloud share text with the shared preview/measure flow: %s", async (share) => {
    const { playback } = setup();
    openTab(t("admin.tabs.hall"));
    fireEvent.click(await screen.findByRole("button", { name: t("admin.hall.addSoundCloud") }));
    fireEvent.paste(screen.getByRole("textbox"), { clipboardData: { getData: () => share } });
    await screen.findByText("Track");
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: t("playback.add.submit") }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(playback.dto("hall").nowPlaying?.item).toMatchObject({ source: "SOUNDCLOUD", durationMs: 120000, sourceUrl: "https://soundcloud.com/a/b" });
  });
  it("adds a SoundCloud link with the measured preview duration and leaves server errors in the dialog", async () => {
    const { playback } = setup();
    openTab(t("admin.tabs.hall"));
    fireEvent.click(await screen.findByRole("button", { name: t("admin.hall.addSoundCloud") }));
    const dialog = screen.getByRole("dialog");
    const input = within(dialog).getByRole("textbox", { name: t("playback.soundcloud.label") });
    fireEvent.change(input, { target: { value: "https://example.com" } });
    expect(within(dialog).getByRole("alert").textContent).toBe(t("playback.soundcloud.invalid"));
    fireEvent.change(input, { target: { value: "https://soundcloud.com/artist/dQw4w9WgXcQ" } });
    await waitFor(() => expect((within(dialog).getByRole("button", { name: t("playback.add.submit") }) as HTMLButtonElement).disabled).toBe(false));
    server.use(http.post("*/api/admin/hall-playlist", () => HttpResponse.json({ code: "PLY-014", message: "unplayable" }, { status: 400 })));
    fireEvent.click(within(dialog).getByRole("button", { name: t("playback.add.submit") }));
    expect((await within(dialog).findByRole("alert")).textContent).toBe(t("playback.soundcloud.invalid"));
    server.resetHandlers();
    // Restore the real mock handlers after the one refused request.
    server.use(...playback.handlers);
    fireEvent.click(within(dialog).getByRole("button", { name: t("playback.add.submit") }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(playback.dto("hall").nowPlaying?.item).toMatchObject({ source: "SOUNDCLOUD", durationMs: 120_000 });
  });

  it("starts empty with the hint, adds from my uploads, orders and deletes", async () => {
    const { playback } = setup({
      uploads: [
        { id: "u1", title: "첫 곡" },
        { id: "u2", title: "둘째 곡" },
        { id: "u3", title: "셋째 곡" },
      ],
    });
    openTab(t("admin.tabs.hall"));
    expect(await screen.findByText(t("admin.hall.empty"))).toBeTruthy();

    for (const title of ["첫 곡", "둘째 곡", "셋째 곡"]) {
      fireEvent.click(await screen.findByRole("button", { name: t("admin.hall.addLabel", { title }) }));
      expect(await screen.findByText(t("admin.hall.added", { title }))).toBeTruthy();
    }
    const list = await screen.findByRole("region", { name: t("admin.hall.listLabel") });
    await waitFor(() => expect(within(list).getByText("셋째 곡")).toBeTruthy());
    expect(playback.dto("hall").nowPlaying?.item.title).toBe("첫 곡");
    expect(within(list).queryByRole("button", { name: t("admin.hall.moveUp", { title: "둘째 곡" }) })).toBeNull();

    fireEvent.click(within(list).getByRole("button", { name: t("admin.hall.moveDown", { title: "둘째 곡" }) }));
    await waitFor(() => expect(playback.dto("hall").upcoming.map((i) => i.title)).toEqual(["셋째 곡", "둘째 곡"]));

    fireEvent.click(within(list).getByRole("button", { name: t("admin.hall.remove", { title: "첫 곡" }) }));
    expect(await screen.findByText(t("admin.hall.removed", { title: "첫 곡" }))).toBeTruthy();
    expect(playback.dto("hall").nowPlaying?.item.title).toBe("셋째 곡");
  });

  it("sets the hall's D", async () => {
    const { playback } = setup();
    openTab(t("admin.tabs.hall"));
    const slider = await screen.findByRole("slider", { name: t("settings.studio.delay.label") });
    fireEvent.change(slider, { target: { value: "450" } });
    fireEvent.click(screen.getByRole("button", { name: t("settings.studio.delay.save") }));
    expect(await screen.findByText(t("admin.hall.delaySaved", { seconds: "0.45" }))).toBeTruthy();
    expect(playback.dto("hall").listenerDelayMs).toBe(450);
    expect(screen.queryByText(t("settings.studio.delay.saved", { seconds: "0.45" }))).toBeNull();
  });

  it("without uploads points to settings 내 업로드", async () => {
    setup();
    openTab(t("admin.tabs.hall"));
    expect(await screen.findByText(t("admin.hall.noUploads"), { exact: false })).toBeTruthy();
    expect(screen.getByRole("link", { name: t("settings.uploads.heading") }).getAttribute("href")).toBe("/settings#my-uploads");
  });

  it("shows PLY-013 when the upload is gone", async () => {
    const { uploads } = setup({ uploads: [{ id: "u1", title: "사라질 곡" }] });
    openTab(t("admin.tabs.hall"));
    const add = await screen.findByRole("button", { name: t("admin.hall.addLabel", { title: "사라질 곡" }) });
    uploads.items().splice(0);
    fireEvent.click(add);
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.uploadGone"));
  });
});

it.each(["산책 by 최강성윤", "Listen https://soundcloud.com/a/sets/b"])("rejects invalid hall share text: %s", async (share) => {
  setup();
  openTab(t("admin.tabs.hall"));
  fireEvent.click(await screen.findByRole("button", { name: t("admin.hall.addSoundCloud") }));
  expect(fireEvent.paste(screen.getByRole("textbox"), { clipboardData: { getData: () => share } })).toBe(true);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: share } });
  const dialog = screen.getByRole("dialog");
  expect(within(dialog).getByRole("alert").textContent).toBe(t("playback.soundcloud.invalid"));
  expect(within(dialog).getByRole("button", { name: t("playback.add.submit") })).toHaveProperty("disabled", true);
});

it("admin hall resolves a short link before preview and submits canonical URL with measured duration", async () => {
  let posted: unknown;
  const resolve = vi.fn();
  setup();
  server.use(
    http.get("*/api/admin/hall-playlist/soundcloud/resolve", ({ request }) => {
      resolve(new URL(request.url).searchParams.get("input"));
      return HttpResponse.json({ url: "https://soundcloud.com/canonical/hall", title: "Track", artworkUrl: null });
    }),
    http.post("*/api/admin/hall-playlist", async ({ request }) => {
      posted = await request.json();
      return HttpResponse.json({ id: "added" }, { status: 201 });
    }),
  );
  openTab(t("admin.tabs.hall"));
  fireEvent.click(await screen.findByRole("button", { name: t("admin.hall.addSoundCloud") }));
  fireEvent.change(screen.getByRole("textbox", { name: t("playback.soundcloud.label") }), { target: { value: "https://on.soundcloud.com/hall" } });
  await screen.findByText("Track");
  expect(resolve).toHaveBeenCalledWith("https://on.soundcloud.com/hall");
  expect(new URL(document.querySelector("iframe")!.src).searchParams.get("url")).toBe("https://soundcloud.com/canonical/hall");
  fireEvent.click(screen.getByRole("button", { name: t("playback.add.submit") }));
  await waitFor(() => expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/canonical/hall", durationMs: 120000 }));
});
