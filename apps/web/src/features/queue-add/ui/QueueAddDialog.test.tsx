// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { createUploadMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { QueueAddDialog } from "./QueueAddDialog";

vi.mock("@/shared/config/features", () => ({ features: { bagLibrary: false, perform: false } }));

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer(http.get("*/api/studios/:studioId/queue/soundcloud/resolve", ({ request }) =>
  HttpResponse.json({ url: new URL(request.url).searchParams.get("input"), title: "SC title", artworkUrl: null })));
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  vi.useRealTimers();
});
afterAll(() => server.close());

function fakeSoundCloud() {
  const Widget = Object.assign(() => ({
    bind(event: string, cb: () => void) { if (event === "ready") queueMicrotask(cb); }, unbind() {}, pause() {},
    getDuration(cb: (n: number) => void) { cb(120000); },
    getCurrentSound(cb: (sound: object) => void) { cb({ title: "SC title" }); },
  }), { Events: { READY: "ready", ERROR: "error" } });
  return async () => ({ Widget });
}

const FAKE_UPLOADED = "fake-uploaded";
const FAKE_CANCEL = "fake-cancel";

type RenderUploadForm = NonNullable<Parameters<typeof QueueAddDialog>[0]["renderUploadForm"]>;

function setup({
  uploads = createUploadMock(),
  renderUploadForm,
  sc = fakeSoundCloud(),
}: { sc?: import("../model/soundcloud-preview").LoadSoundCloudPreviewApi; uploads?: ReturnType<typeof createUploadMock>; renderUploadForm?: RenderUploadForm } = {}) {
  server.use(...uploads.handlers);
  const onClose = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <QueueAddDialog studioId={STUDIO} onClose={onClose} loadSoundCloudApi={sc} renderUploadForm={renderUploadForm} />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return { onClose };
}

const STUDIO = "public-1";
const addButton = () => screen.getByRole("button", { name: t("playback.add.submit") });

describe("QueueAddDialog — SoundCloud default and form behavior", () => {
  it("selects the link tab by default and preserves two-tab keyboard navigation", () => {
    setup();
    const [link, uploads] = screen.getAllByRole("tab");
    expect(link!.getAttribute("aria-selected")).toBe("true");
    expect(link!.textContent).toBe(t("playback.soundcloud.label"));
    expect(uploads!.tabIndex).toBe(-1);
    fireEvent.keyDown(link!, { key: "ArrowRight" });
    expect(document.activeElement).toBe(uploads);
    expect(uploads!.getAttribute("aria-selected")).toBe("true");
    fireEvent.keyDown(uploads!, { key: "ArrowRight" });
    expect(document.activeElement).toBe(link);
    fireEvent.keyDown(link!, { key: "ArrowLeft" });
    expect(document.activeElement).toBe(uploads);
  });

  it("rejects an invalid link before posting and closes after a measured add", async () => {
    let posted: unknown;
    server.use(http.post("*/api/studios/public-1/queue", async ({ request }) => {
      posted = await request.json();
      return HttpResponse.json({ id: "new" }, { status: 201 });
    }));
    const { onClose } = setup();
    const input = screen.getByRole("textbox", { name: t("playback.soundcloud.label") });
    fireEvent.change(input, { target: { value: "https://example.com/song" } });
    expect(screen.getByRole("alert").textContent).toBe(t("playback.soundcloud.invalid"));
    expect(addButton()).toHaveProperty("disabled", true);
    expect(posted).toBeUndefined();
    fireEvent.change(input, { target: { value: "https://soundcloud.com/a/b" } });
    await screen.findByText("SC title");
    fireEvent.click(addButton());
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
    expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/a/b", durationMs: 120000 });
  });

  it.each([
    [400, "PLY-003", "playback.error.badDuration"],
    [409, "PLY-004", "playback.error.queueFull"],
    [403, "PLY-005", "playback.error.notInside"],
    [429, "COM-429", "playback.error.tooMany"],
  ] as const)("keeps %s/%s inline and clears it when the link changes", async (status, code, key) => {
    server.use(http.post("*/api/studios/public-1/queue", () => HttpResponse.json({ code }, { status })));
    const { onClose } = setup();
    const input = screen.getByRole("textbox", { name: t("playback.soundcloud.label") });
    fireEvent.change(input, { target: { value: "https://soundcloud.com/a/b" } });
    await screen.findByText("SC title");
    fireEvent.click(addButton());
    expect((await screen.findByRole("alert")).textContent).toBe(t(key));
    expect(onClose).not.toHaveBeenCalled();
    fireEvent.change(input, { target: { value: "https://soundcloud.com/a/c" } });
    expect(screen.queryByRole("alert")).toBeNull();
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

it.each(["Listen to 산책 by 최강성윤 on #SoundCloud\nhttps://soundcloud.com/a/b", "Listen to 산책\r\nhttps://soundcloud.com/a/b\r\n뒤의 설명", "산책 https://soundcloud.com/a/b.,;:!?)]}>\"'，。；：！？）］｝＞＂＇", "https://example.com/first 산책 https://soundcloud.com/a/b"])("pastes share text into the studio dialog: %s", async (share) => {
  let posted: unknown;
  server.use(http.post("*/api/studios/public-1/queue", async ({ request }) => {
    posted = await request.json();
    return HttpResponse.json({ id: "new" }, { status: 201 });
  }));
  const { onClose } = setup();
  fireEvent.paste(screen.getByRole("textbox"), { clipboardData: { getData: () => share } });
  await screen.findByText("SC title");
  const frame = document.querySelector("iframe")!;
  expect(new URL(frame.src).searchParams.get("url")).toBe("https://soundcloud.com/a/b");
  fireEvent.click(addButton());
  await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  expect(posted).toEqual({ source: "SOUNDCLOUD", url: "https://soundcloud.com/a/b", durationMs: 120000 });
});
it.each(["산책 by 최강성윤", "Listen https://soundcloud.com/a/sets/b"])("rejects invalid share text in the studio dialog: %s", (share) => {
  setup();
  expect(fireEvent.paste(screen.getByRole("textbox"), { clipboardData: { getData: () => share } })).toBe(true);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: share } });
  expect(screen.getByRole("alert").textContent).toBe(t("playback.soundcloud.invalid"));
  expect(addButton()).toHaveProperty("disabled", true);
});

it("uses only the upload cancel while uploading and restores shell dismissal on return", async () => {
  const { onClose } = setup({ renderUploadForm: ({ onCancel }) => <button onClick={onCancel}>{t("upload.form.cancel")}</button> });
  fireEvent.click(screen.getByRole("tab", { name: t("playback.add.uploadsTab") }));
  fireEvent.click(screen.getByRole("button", { name: t("playback.add.newUpload") }));
  expect(screen.getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  expect(screen.queryByRole("button", { name: t("common.close") })).toBeNull();
  fireEvent.keyDown(document, { key: "Escape" });
  expect(onClose).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole("button", { name: t("upload.form.cancel") }));
  expect(screen.getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  expect(screen.getByRole("button", { name: t("common.close") })).toBeTruthy();
});
