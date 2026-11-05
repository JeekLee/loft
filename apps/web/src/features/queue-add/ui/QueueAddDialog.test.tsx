// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { createUploadMock, errorBody } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import type { PreviewApi, PreviewPlayerOptions } from "../model/youtube-preview";
import { QueueAddDialog } from "./QueueAddDialog";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  vi.useRealTimers();
});
afterAll(() => server.close());

/** A fake `YT` namespace: each player reports `duration` seconds once ready (0 = unknown), or an error code. */
function fakeYT({ duration = 213, error }: { duration?: number; error?: number } = {}) {
  const players: { element: HTMLElement; options: PreviewPlayerOptions; destroyed: boolean }[] = [];
  const api: PreviewApi = {
    Player: class {
      private readonly record;
      constructor(element: HTMLElement, options: PreviewPlayerOptions) {
        this.record = { element, options, destroyed: false };
        players.push(this.record);
        queueMicrotask(() => (error === undefined ? options.events.onReady() : options.events.onError({ data: error })));
      }
      getDuration() {
        return duration;
      }
      destroy() {
        this.record.destroyed = true;
      }
    },
  };
  return { api, players, load: vi.fn(() => Promise.resolve(api)) };
}

const FAKE_UPLOADED = "fake-uploaded";
const FAKE_CANCEL = "fake-cancel";

type RenderUploadForm = NonNullable<Parameters<typeof QueueAddDialog>[0]["renderUploadForm"]>;

function setup({
  yt = fakeYT(),
  uploads = createUploadMock(),
  renderUploadForm,
  sc,
}: { sc?: import("../model/soundcloud-preview").LoadSoundCloudPreviewApi; yt?: ReturnType<typeof fakeYT>; uploads?: ReturnType<typeof createUploadMock>; renderUploadForm?: RenderUploadForm } = {}) {
  server.use(...uploads.handlers);
  const onClose = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <QueueAddDialog studioId={STUDIO} onClose={onClose} loadYouTubeApi={yt.load} loadSoundCloudApi={sc} renderUploadForm={renderUploadForm} />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return { onClose, yt };
}

const STUDIO = "public-1";
const urlInput = () => screen.getByRole("textbox", { name: t("playback.add.urlLabel") });
const addButton = () => screen.getByRole("button", { name: t("playback.add.submit") });
const paste = (url: string) => fireEvent.change(urlInput(), { target: { value: url } });

describe("QueueAddDialog — YouTube 링크", () => {
  it("previews the pasted video in a visible ≥ 200 px player, measures it, and posts the url with durationMs", async () => {
    let body: unknown = null;
    server.use(
      http.post("*/api/studios/public-1/queue", async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ id: "i1" }, { status: 201 });
      }),
    );
    const { onClose, yt } = setup();
    expect(screen.getByRole("tab", { name: t("playback.add.youtubeTab") }).getAttribute("aria-selected")).toBe("true");
    expect((addButton() as HTMLButtonElement).disabled).toBe(true);
    paste("https://youtu.be/dQw4w9WgXcQ");
    const preview = await screen.findByRole("region", { name: t("playback.add.preview") });
    expect(preview.className).toContain("min-h-video");
    await screen.findByText(t("playback.add.duration", { duration: "3:33" }));
    expect(yt.players[0]?.options.videoId).toBe("dQw4w9WgXcQ");
    expect(yt.players[0]?.options.host).toBe("https://www.youtube-nocookie.com");
    expect(preview.contains(yt.players[0]!.element)).toBe(true);
    fireEvent.click(addButton());
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(body).toEqual({ source: "YOUTUBE", url: "https://youtu.be/dQw4w9WgXcQ", durationMs: 213_000 });
    cleanup();
    expect(yt.players[0]?.destroyed).toBe(true);
  });

  it("keeps 추가 off while measuring, and posts without durationMs when the length stays unknown", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "setInterval", "clearInterval"] });
    let body: unknown = null;
    server.use(
      http.post("*/api/studios/public-1/queue", async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ id: "i1" }, { status: 201 });
      }),
    );
    setup({ yt: fakeYT({ duration: 0 }) });
    paste("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    await act(async () => {});
    expect(screen.getByText(t("playback.add.measuring"))).toBeTruthy();
    expect((addButton() as HTMLButtonElement).disabled).toBe(true);
    await act(async () => vi.advanceTimersByTime(6000));
    expect((addButton() as HTMLButtonElement).disabled).toBe(false);
    vi.useRealTimers();
    fireEvent.click(addButton());
    await waitFor(() => expect(body).toEqual({ source: "YOUTUBE", url: "https://www.youtube.com/watch?v=dQw4w9WgXcQ" }));
  });

  it("says a link is not YouTube before posting anything", () => {
    setup();
    paste("https://example.com/song");
    expect(screen.getByRole("alert").textContent).toBe(t("playback.error.notYouTube"));
    expect((addButton() as HTMLButtonElement).disabled).toBe(true);
  });

  it("a video YouTube refuses to embed (preview error 150) says it cannot be played", async () => {
    setup({ yt: fakeYT({ error: 150 }) });
    paste("https://youtu.be/dQw4w9WgXcQ");
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.unplayableVideo"));
    expect((addButton() as HTMLButtonElement).disabled).toBe(true);
  });

  it.each([
    [400, "PLY-001", "playback.error.notYouTube"],
    [400, "PLY-002", "playback.error.unplayableVideo"],
    [400, "PLY-003", "playback.error.badDuration"],
    [409, "PLY-004", "playback.error.queueFull"],
    [403, "PLY-005", "playback.error.notInside"],
    [429, "COM-429", "playback.error.tooMany"],
  ] as const)("shows the server's %d %s in the dialog", async (status, code, key) => {
    server.use(http.post("*/api/studios/public-1/queue", () => HttpResponse.json(errorBody(code), { status })));
    const { onClose } = setup();
    paste("https://youtu.be/dQw4w9WgXcQ");
    await screen.findByText(t("playback.add.duration", { duration: "3:33" }));
    fireEvent.click(addButton());
    expect((await screen.findByRole("alert")).textContent).toBe(t(key));
    expect(onClose).not.toHaveBeenCalled();
  });
});

describe("QueueAddDialog — review fixes", () => {
  it("a server error for one link goes away when the link changes (M1)", async () => {
    server.use(http.post("*/api/studios/public-1/queue", () => HttpResponse.json(errorBody("PLY-002"), { status: 400 })));
    setup();
    paste("https://youtu.be/dQw4w9WgXcQ");
    await screen.findByText(t("playback.add.duration", { duration: "3:33" }));
    fireEvent.click(addButton());
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.unplayableVideo"));
    paste("https://youtu.be/aaaaaaaaaaa");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("the tabs follow the WAI-ARIA pattern: arrow keys move and focus, only the selected tab is in the tab order (M7)", () => {
    setup();
    const [youtube, soundcloud, uploads] = screen.getAllByRole("tab");
    expect(youtube!.tabIndex).toBe(0);
    expect(uploads!.tabIndex).toBe(-1);
    fireEvent.keyDown(youtube!, { key: "ArrowRight" });
    expect(document.activeElement).toBe(soundcloud);
    fireEvent.keyDown(soundcloud!, { key: "ArrowRight" });
    expect(uploads!.getAttribute("aria-selected")).toBe("true");
    expect(document.activeElement).toBe(uploads);
    fireEvent.keyDown(uploads!, { key: "ArrowRight" });
    expect(youtube!.getAttribute("aria-selected")).toBe("true");
    fireEvent.keyDown(youtube!, { key: "ArrowLeft" });
    expect(uploads!.getAttribute("aria-selected")).toBe("true");
  });
});

describe("QueueAddDialog — 내 업로드", () => {
  it("lists my uploads and adds one as an UPLOAD item; no perform checkbox (VITE_FEATURE_PERFORM off)", async () => {
    let body: unknown = null;
    server.use(
      http.post("*/api/studios/public-1/queue", async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ id: "i1" }, { status: 201 });
      }),
    );
    const { onClose } = setup({ uploads: createUploadMock({ uploads: [{ id: "u1", title: "비 오는 날", durationMs: 125_000 }] }) });
    fireEvent.click(screen.getByRole("tab", { name: t("playback.add.uploadsTab") }));
    const list = await screen.findByRole("list", { name: t("playback.add.uploadsLabel") });
    expect(within(list).getByText("비 오는 날")).toBeTruthy();
    expect(within(list).getByText("2:05")).toBeTruthy();
    expect(screen.queryByRole("checkbox")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: t("playback.add.addUpload", { title: "비 오는 날" }) }));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(body).toEqual({ source: "UPLOAD", uploadId: "u1" });
  });

  it("an empty library points to settings 내 업로드", async () => {
    setup();
    fireEvent.click(screen.getByRole("tab", { name: t("playback.add.uploadsTab") }));
    expect(await screen.findByText(t("playback.add.uploadsEmpty"))).toBeTruthy();
    expect(screen.getByRole("link", { name: t("playback.add.newUpload") }).getAttribute("href")).toBe("/settings#my-uploads");
  });

  it("새 mp3 올리기 opens the upload form in the dialog (P9), and back to the list after uploading", async () => {
    const uploads = createUploadMock({ uploads: [{ id: "u1", title: "있던 곡" }] });
    const renderUploadForm: RenderUploadForm = ({ onUploaded, onCancel }) => (
      <div>
        <button type="button" aria-label={FAKE_UPLOADED} onClick={onUploaded} />
        <button type="button" aria-label={FAKE_CANCEL} onClick={onCancel} />
      </div>
    );
    const { onClose } = setup({ uploads, renderUploadForm });
    fireEvent.click(screen.getByRole("tab", { name: t("playback.add.uploadsTab") }));
    await screen.findByRole("list", { name: t("playback.add.uploadsLabel") });
    expect(screen.queryByRole("link", { name: t("playback.add.newUpload") })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: t("playback.add.newUpload") }));
    expect(screen.queryByRole("list", { name: t("playback.add.uploadsLabel") })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: FAKE_CANCEL }));
    expect(await screen.findByRole("list", { name: t("playback.add.uploadsLabel") })).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: t("playback.add.newUpload") }));
    fireEvent.click(screen.getByRole("button", { name: FAKE_UPLOADED }));
    expect(await screen.findByText(t("playback.add.newUploadDone"))).toBeTruthy();
    expect(screen.getByRole("list", { name: t("playback.add.uploadsLabel") })).toBeTruthy();
    expect(onClose).not.toHaveBeenCalled();
  });
});

describe("QueueAddDialog — SoundCloud", () => {
  it.each([[400, "PLY-014", "playback.soundcloud.invalid"], [503, "PLY-015", "playback.soundcloud.unavailable"]] as const)("retains server %s/%s inline and submits a measured track", async (status, code, key) => {
    let posted: unknown;
    server.use(http.post("*/api/studios/public-1/queue", async ({ request }) => {
      posted = await request.json();
      return HttpResponse.json({ code }, { status: Number(status) });
    }));
    const Widget = Object.assign(() => ({
      bind(event: string, cb: () => void) { if (event === "ready") queueMicrotask(cb); }, unbind() {}, pause() {},
      getDuration(cb: (n: number) => void) { cb(120000); },
      getCurrentSound(cb: (s: object) => void) { cb({ title: "SC title" }); },
    }), { Events: { READY: "ready", ERROR: "error" } });
    const { onClose } = setup({ sc: async () => ({ Widget }) });
    fireEvent.click(screen.getByRole("tab", { name: t("playback.soundcloud.label") }));
    fireEvent.change(screen.getByRole("textbox"), { target: { value: "https://soundcloud.com/a/b" } });
    await screen.findByText("SC title");
    fireEvent.click(addButton());
    expect((await screen.findByRole("alert")).textContent).toBe(t(key));
    expect(onClose).not.toHaveBeenCalled();
    expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/a/b", durationMs: 120000 });
  });
});
