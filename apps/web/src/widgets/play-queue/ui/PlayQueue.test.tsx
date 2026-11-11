// @vitest-environment jsdom
import { StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { useState } from "react";
import { PanelDisclosureProvider } from "@/shared/ui/panel-disclosure";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { type PlaybackItem, PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { type Viewer, viewerQueryKey } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { createUploadMock, errorBody, mockViewers, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { PlayQueue } from "./PlayQueue";

const flags = vi.hoisted(() => ({ studioManagement: true, studioPlaylist: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
// The dialog's preview loads the real IFrame API through this loader: never in tests.
vi.mock("@/features/playback-player", () => ({ loadSoundCloudApi: () => new Promise(() => {}) }));

const server = setupServer(http.get("*/api/studios/:id", () => HttpResponse.json({ viewerIsRegular: false })));
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  flags.studioManagement = true;
  flags.studioPlaylist = false;
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

const ME = mockViewers.onboarded();
const OTHER = { userId: "other", name: "솔" };

const item = (id: string, title: string, addedBy = { userId: ME.id, name: "루나" }, over: Partial<PlaybackItem> = {}): PlaybackItem => ({
  itemId: id,
  source: "UPLOAD",
  sourceRef: `up-${id}`,
  title,
  durationMs: 185_000,
  thumbnailUrl: null,
  addedBy,
  perform: false,
  hasCover: false,
  ...over,
});

function setup({ upcoming, viewer = ME as Viewer, ownerUserId = "", queuePolicy = "ANYONE", queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } }) }: { upcoming: PlaybackItem[]; viewer?: Viewer; ownerUserId?: string; queuePolicy?: "ANYONE" | "OWNER_AND_REGULARS"; queryClient?: QueryClient }) {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    m.studioEntered({
      studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1, ownerUserId, kind: ownerUserId === "" ? StudioKind.PUBLIC : StudioKind.ALLOCATED },
      seq: 1,
      selfUserId: viewer.id,
      presences: [{ userId: viewer.id, displayName: "루나", tag: "1234" }],
    }),
  );
  const store = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null,
    channelId: "studio:public-1",
    state: { channelId: "studio:public-1", version: 1n, nowPlaying: null, upcoming, listenerDelayMs: 500, queuePolicy },
    player: "idle",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
  }));
  queryClient.setQueryData(viewerQueryKey, viewer);
  let disclose: (open: boolean) => void = () => {};
  function Panel() {
    const [open, setOpen] = useState(true);
    disclose = setOpen;
    return <PanelDisclosureProvider open={open}><PlayQueue /></PanelDisclosureProvider>;
  }
  const mounted = render(
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <WorldProvider world={world}>
          <PlaybackProvider playback={{ store, mountSoundCloud: vi.fn() } as unknown as PlaybackSession}>
            <Panel />
          </PlaybackProvider>
        </WorldProvider>
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return { store, queryClient, unmount: mounted.unmount, disclose: (open: boolean) => disclose(open) };
}

const list = () => screen.getByRole("list", { name: t("playback.queue.listLabel") });
const button = (key: "playback.queue.moveUp" | "playback.queue.moveDown" | "playback.queue.remove", title: string) => screen.queryByRole("button", { name: t(key, { title }) });

describe("PlayQueue", () => {
  it("says the queue is empty and still offers 곡 추가", () => {
    setup({ upcoming: [] });
    expect(screen.getByText(t("playback.queue.empty"))).toBeTruthy();
    expect(screen.getByRole("button", { name: t("playback.queue.add") })).toBeTruthy();
  });

  it("lists title, adder, length and the PERFORM badge", () => {
    setup({ upcoming: [item("a", "첫 곡"), item("b", "둘째 곡", OTHER, { perform: true, durationMs: 62_000 })] });
    const rows = within(list()).getAllByRole("listitem");
    expect(rows).toHaveLength(2);
    expect(within(rows[0]!).getByText("첫 곡")).toBeTruthy();
    expect(within(rows[0]!).getByText(t("playback.queue.meta", { name: "루나", duration: "3:05" }))).toBeTruthy();
    expect(within(rows[0]!).queryByText(t("playback.perform"))).toBeNull();
    expect(within(rows[1]!).getByText(t("playback.perform"))).toBeTruthy();
    expect(within(rows[1]!).getByText(t("playback.queue.meta", { name: "솔", duration: "1:02" }))).toBeTruthy();
  });

  it("public studio: buttons only on my own items; no 위로 on the first, no 아래로 on the last", () => {
    setup({ upcoming: [item("a", "내 곡 1"), item("b", "남의 곡", OTHER), item("c", "내 곡 2")] });
    expect(button("playback.queue.moveUp", "내 곡 1")).toBeNull();
    expect(button("playback.queue.moveDown", "내 곡 1")).toBeTruthy();
    expect(button("playback.queue.remove", "내 곡 1")).toBeTruthy();
    expect(button("playback.queue.moveUp", "남의 곡")).toBeNull();
    expect(button("playback.queue.moveDown", "남의 곡")).toBeNull();
    expect(button("playback.queue.remove", "남의 곡")).toBeNull();
    expect(button("playback.queue.moveUp", "내 곡 2")).toBeTruthy();
    expect(button("playback.queue.moveDown", "내 곡 2")).toBeNull();
  });

  it("public studio: an admin gets the buttons on everyone's items", () => {
    setup({ upcoming: [item("a", "남의 곡", OTHER), item("b", "또 남의 곡", OTHER)], viewer: mockViewers.admin() });
    expect(button("playback.queue.remove", "남의 곡")).toBeTruthy();
    expect(button("playback.queue.moveDown", "남의 곡")).toBeTruthy();
  });

  it("allocated studio: anyone inside may move and delete; the buttons call the P5 endpoints", async () => {
    const calls: string[] = [];
    server.use(
      http.put("*/api/studios/public-1/queue/:itemId/position", async ({ params, request }) => {
        calls.push(`move ${String(params.itemId)} ${JSON.stringify(await request.json())}`);
        return new HttpResponse(null, { status: 204 });
      }),
      http.delete("*/api/studios/public-1/queue/:itemId", ({ params }) => {
        calls.push(`delete ${String(params.itemId)}`);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    setup({ upcoming: [item("a", "곡 A", OTHER), item("b", "곡 B", OTHER)], ownerUserId: "owner-1" });
    fireEvent.click(button("playback.queue.moveUp", "곡 B")!);
    fireEvent.click(button("playback.queue.moveDown", "곡 A")!);
    fireEvent.click(button("playback.queue.remove", "곡 A")!);
    await waitFor(() => expect(calls).toHaveLength(3));
    expect(calls).toEqual(expect.arrayContaining(['move b {"index":0}', 'move a {"index":1}', "delete a"]));
  });

  it("shows a refused change inline (PLY-006)", async () => {
    server.use(http.delete("*/api/studios/public-1/queue/:itemId", () => HttpResponse.json(errorBody("PLY-006"), { status: 403 })));
    setup({ upcoming: [item("a", "내 곡")] });
    fireEvent.click(button("playback.queue.remove", "내 곡")!);
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.forbidden"));
  });

  it("a refused change's message goes when the next state arrives (review M2)", async () => {
    server.use(http.delete("*/api/studios/public-1/queue/:itemId", () => HttpResponse.json(errorBody("PLY-007"), { status: 404 })));
    const { store } = setup({ upcoming: [item("a", "내 곡")] });
    fireEvent.click(button("playback.queue.remove", "내 곡")!);
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.gone"));
    act(() => store.setState((s) => ({ state: { ...s.state!, version: 2n, upcoming: [] } })));
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("곡 추가 opens the dialog for this studio", async () => {
    server.use(...createUploadMock().handlers);
    setup({ upcoming: [] });
    fireEvent.click(screen.getByRole("button", { name: t("playback.queue.add") }));
    expect(await screen.findByRole("dialog", { name: t("playback.add.title") })).toBeTruthy();
  });

  it("the dialog's 새 mp3 올리기 uploads right there with the my-uploads form (P9)", async () => {
    const uploads = createUploadMock();
    server.use(...uploads.handlers);
    setup({ upcoming: [] });
    fireEvent.click(screen.getByRole("button", { name: t("playback.queue.add") }));
    const dialog = await screen.findByRole("dialog", { name: t("playback.add.title") });
    fireEvent.click(within(dialog).getByRole("tab", { name: t("playback.add.uploadsTab") }));
    fireEvent.click(await within(dialog).findByRole("button", { name: t("playback.add.newUpload") }));
    const form = within(dialog).getByRole("form", { name: t("upload.form.title") });
    fireEvent.change(within(form).getByLabelText(t("upload.form.file")), {
      target: { files: [new File([new Uint8Array(8)], "s.mp3", { type: "audio/mpeg" })] },
    });
    fireEvent.change(within(form).getByLabelText(t("upload.form.songTitle")), { target: { value: "방금 올린 곡" } });
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    expect(await within(dialog).findByText(t("playback.add.newUploadDone"))).toBeTruthy();
    const list = await within(dialog).findByRole("list", { name: t("playback.add.uploadsLabel") });
    expect(await within(list).findByText("방금 올린 곡")).toBeTruthy();
  });

  it("touch targets are at least 40 px (min-h-10) for every row button", () => {
    setup({ upcoming: [item("a", "곡 A", OTHER), item("b", "곡 B", OTHER)], ownerUserId: "owner-1" });
    for (const b of within(list()).getAllByRole("button")) expect(b.className).toMatch(/\bmin-h-10\b/u);
    expect(screen.getByRole("button", { name: t("playback.queue.add") }).className).toMatch(/\bmin-h-10\b/u);
  });
});

it("restricted policy keeps my delete but hides all my move controls and other members' delete", async () => {
  setup({ upcoming: [item("own", "내 곡"), item("other", "남의 곡", OTHER)], ownerUserId: "owner", queuePolicy: "OWNER_AND_REGULARS" });
  await waitFor(() => expect(button("playback.queue.remove", "내 곡")).toBeTruthy());
  expect(button("playback.queue.moveDown", "내 곡")).toBeNull();
  expect(button("playback.queue.moveUp", "남의 곡")).toBeNull();
  expect(button("playback.queue.remove", "남의 곡")).toBeNull();
});

it("uses the realtime owner and refreshes regular status on policy change and panel reopen", async () => {
  let regular = true;
  let reads = 0;
  server.use(http.get("*/api/studios/public-1", () => { reads++; return HttpResponse.json({ viewerIsRegular: regular }); }));
  const upcoming = [item("a", "곡 A", OTHER), item("b", "곡 B", OTHER)];
  const panel = setup({ upcoming, ownerUserId: "owner", queuePolicy: "OWNER_AND_REGULARS" });
  await waitFor(() => expect(button("playback.queue.moveDown", "곡 A")).toBeTruthy());
  expect(reads).toBe(1);
  regular = false;
  act(() => panel.store.setState((s) => ({ state: { ...s.state!, queuePolicy: "ANYONE", version: 2n } })));
  await waitFor(() => expect(reads).toBe(2));
  act(() => panel.store.setState((s) => ({ state: { ...s.state!, queuePolicy: "OWNER_AND_REGULARS", version: 3n } })));
  await waitFor(() => expect(reads).toBe(3));
  await waitFor(() => expect(button("playback.queue.remove", "곡 A")).toBeNull());
  panel.unmount();
  regular = true;
  const reopened = setup({ upcoming, ownerUserId: "owner", queuePolicy: "OWNER_AND_REGULARS", queryClient: panel.queryClient });
  await waitFor(() => expect(reads).toBe(4));
  await waitFor(() => expect(button("playback.queue.remove", "곡 A")).toBeTruthy());
  reopened.unmount();
  setup({ upcoming, ownerUserId: ME.id, queuePolicy: "OWNER_AND_REGULARS" });
  expect(button("playback.queue.moveDown", "곡 A")).toBeTruthy();
});

it("refetches regular status when a still-mounted drawer is reopened", async () => {
  let reads = 0;
  let regular = true;
  server.use(http.get("*/api/studios/public-1", () => { reads++; return HttpResponse.json({ viewerIsRegular: regular }); }));
  const panel = setup({ upcoming: [item("a", "남의 곡", OTHER)], ownerUserId: "owner", queuePolicy: "OWNER_AND_REGULARS" });
  await waitFor(() => expect(button("playback.queue.remove", "남의 곡")).toBeTruthy());
  act(() => panel.disclose(false));
  regular = false;
  act(() => panel.disclose(true));
  await waitFor(() => expect(reads).toBe(2));
  await waitFor(() => expect(button("playback.queue.remove", "남의 곡")).toBeNull());
});

 it("flag off preserves legacy controls for a restricted studio without a regular lookup", async () => {
  flags.studioManagement = false;
  let reads = 0;
  server.use(http.get("*/api/studios/:id", () => { reads++; return HttpResponse.json({ viewerIsRegular: false }); }));
  setup({ upcoming: [item("a", "내 곡"), item("b", "남의 곡", OTHER)], ownerUserId: "owner", queuePolicy: "OWNER_AND_REGULARS" });
  expect(button("playback.queue.moveDown", "내 곡")).toBeTruthy();
  expect(button("playback.queue.moveUp", "남의 곡")).toBeTruthy();
  expect(button("playback.queue.remove", "남의 곡")).toBeTruthy();
  await act(async () => {});
  expect(reads).toBe(0);
});

it("credits upcoming SoundCloud rows even with bag library off", () => {
  setup({ upcoming: [item("sc", "SC track", OTHER, { source: "SOUNDCLOUD", sourceUrl: "https://soundcloud.com/forss/flickermood" }), item("mp3", "Upload")] });
  const row = within(list()).getByText("SC track").closest("li")!;
  const link = within(row).getByRole("link", { name: t("playback.soundcloud.listen") });
  expect(link.getAttribute("href")).toBe("https://soundcloud.com/forss/flickermood");
  expect(link.querySelector("[data-soundcloud-mark]")).toBeTruthy();
  expect(link.getAttribute("target")).toBe("_blank"); expect(link.getAttribute("rel")).toBe("noopener noreferrer");
  expect(within(list()).getByText("Upload").closest("li")!.querySelector("[data-soundcloud-credit]")).toBeNull();
});

it.each(["A", "B", "C"] as const)("playlist panel %s", mode => {
  flags.studioPlaylist = true;
  const { store } = setup({ upcoming: mode === "B" ? [item("queue", "큐 곡 제목")] : [] });
  const song = { item: item("current", "지금 곡"), startedAtServerMs: 0, delayMs: 0, fromPlaylist: mode !== "C" };
  act(() => store.setState({ state: { ...store.getState().state!, nowPlaying: song, playlistSize: 6, playlistIndex: 2, playlistNext: [item("next", "다음 목록 곡")] }, presentedNowPlaying: song }));
  expect(screen.getByText(t(`studioPlaylist.${mode}`))).toBeTruthy();
  if (mode === "A") expect(screen.getByText("다음 목록 곡")).toBeTruthy();
  flags.studioPlaylist = false;
  act(() => store.setState({ state: { ...store.getState().state!, version: 2n } }));
  expect(screen.queryByText(t(`studioPlaylist.${mode}`))).toBeNull();
  if (mode !== "B") expect(screen.getByText(t("playback.queue.empty"))).toBeTruthy();
});

it("panel A splits server SoundCloud author/title and keeps the upload adder", () => {
  flags.studioPlaylist = true;
  const { store } = setup({ upcoming: [] });
  const song = { item: item("p", "현재"), startedAtServerMs: 0, delayMs: 500, fromPlaylist: true };
  const next = [item("sc", "Forss - Flickermood", { userId: ME.id, name: "루나" }, { source: "SOUNDCLOUD" }), item("up", "느린 오후", { userId: ME.id, name: "새벽" }), item("fallback", "이름 없는 업로드", { userId: ME.id, name: "" })];
  act(() => store.setState({ state: { ...store.getState().state!, nowPlaying: song, playlistSize: 3, playlistNext: next }, presentedNowPlaying: song }));
  const row = screen.getByText("Flickermood").closest("li")!;
  expect(within(row).getByText("Forss")).toBeTruthy();
  expect(within(row).queryByText("루나")).toBeNull();
  expect(within(screen.getByText("느린 오후").closest("li")!).getByText("새벽")).toBeTruthy();
  expect(within(screen.getByText("이름 없는 업로드").closest("li")!).getByText(t("library.myUpload"))).toBeTruthy();
});
