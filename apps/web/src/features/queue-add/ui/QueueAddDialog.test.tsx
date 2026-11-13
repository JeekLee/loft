// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { createUploadMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { QueueAddDialog } from "./QueueAddDialog";

vi.mock("@/shared/config/features", () => ({ features: { perform: false } }));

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
  fireEvent.click(screen.getByRole("tab", { name: t("playback.add.linkTab") }));
  return { onClose };
}

const STUDIO = "public-1";
const addButton = () => screen.getByRole("button", { name: t("playback.add.submit") });

describe("QueueAddDialog — SoundCloud form behavior", () => {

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
    fireEvent.click(screen.getByRole("tab", { name: t("playback.add.linkTab") }));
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
