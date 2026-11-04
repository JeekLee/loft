// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { queueApi } from "@/shared/api/playback";
import { createPlaybackMock, createUploadMock, type UploadMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { MyUploadsManager } from "./MyUploadsManager";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());

const MB = 1024 * 1024;

const sized = (name: string, size: number, type: string) => {
  const file = new File([new Uint8Array(8)], name, { type });
  Object.defineProperty(file, "size", { value: size });
  return file;
};

function setup(options: UploadMockOptions = {}) {
  const uploads = createUploadMock(options);
  const requests: string[] = [];
  server.events.removeAllListeners();
  server.events.on("request:start", ({ request }) => {
    if (request.method !== "GET") requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
  server.use(...uploads.handlers);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MyUploadsManager />
    </QueryClientProvider>,
  );
  return { uploads, requests };
}

const openForm = async () => {
  fireEvent.click(await screen.findByRole("button", { name: t("upload.open") }));
  return screen.getByRole("form", { name: t("upload.form.title") });
};
const chooseMp3 = (form: HTMLElement, file: File) =>
  fireEvent.change(within(form).getByLabelText(t("upload.form.file")), { target: { files: [file] } });

describe("settings 내 업로드", () => {
  it("shows the quota as 57MB / 200MB and my mp3s with length and size", async () => {
    setup({ uploads: [{ title: "첫 곡", durationMs: 83_000, sizeBytes: 57 * MB, lyricsKind: "LRC" }] });
    expect(await screen.findByText("57MB / 200MB")).toBeTruthy();
    const bar = screen.getByRole("progressbar", { name: t("upload.quota.label") });
    expect(bar.getAttribute("value")).toBe(String(57 * MB));
    expect(bar.getAttribute("max")).toBe(String(200 * MB));
    const list = screen.getByRole("list", { name: t("upload.listLabel") });
    expect(within(list).getByText("첫 곡")).toBeTruthy();
    expect(within(list).getByText(/1:23 · 57MB/u)).toBeTruthy();
    expect(within(list).getByText(t("upload.lyricsBadge.LRC"))).toBeTruthy();
  });

  it("refuses a file over 20 MiB before sending anything", async () => {
    const { requests } = setup();
    const form = await openForm();
    chooseMp3(form, sized("big.mp3", 20 * MB + 1, "audio/mpeg"));
    expect(within(form).getByRole("alert").textContent).toBe(t("upload.error.tooLarge"));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    expect(within(form).getByRole("alert").textContent).toBe(t("upload.error.tooLarge"));
    expect(requests).toEqual([]);
  });

  it("refuses a file that is not an mp3 before sending", async () => {
    const { requests } = setup();
    const form = await openForm();
    chooseMp3(form, sized("song.wav", MB, "audio/wav"));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    expect(within(form).getByRole("alert").textContent).toBe(t("upload.error.notMp3"));
    expect(requests).toEqual([]);
  });

  it("uploads with a title and pasted LRC lyrics (guessed as LRC), then lists it first", async () => {
    const { uploads, requests } = setup({ uploads: [{ title: "옛 곡" }] });
    const form = await openForm();
    chooseMp3(form, new File([new Uint8Array(64)], "song.mp3", { type: "audio/mpeg" }));
    fireEvent.change(within(form).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 곡" } });
    fireEvent.change(within(form).getByLabelText(t("upload.form.lyrics")), {
      target: { value: "[00:01.00]하나\n[00:02.50]둘" },
    });
    expect((within(form).getByLabelText(t("upload.form.kindLrc")) as HTMLInputElement).checked).toBe(true);
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));

    expect(await screen.findByText(t("upload.form.done", { title: "새 곡" }))).toBeTruthy();
    expect(requests).toEqual(["POST /api/uploads"]);
    expect(uploads.items()[0]).toMatchObject({ title: "새 곡", lyricsKind: "LRC" });
    await waitFor(() => {
      const titles = within(screen.getByRole("list", { name: t("upload.listLabel") }))
        .getAllByRole("listitem")
        .map((li) => li.textContent);
      expect(titles[0]).toContain("새 곡");
      expect(titles[1]).toContain("옛 곡");
    });
    expect(screen.queryByRole("form", { name: t("upload.form.title") })).toBeNull();
  });

  it("guesses TEXT for plain lyrics, and keeps the user's switch", async () => {
    const { uploads } = setup();
    const form = await openForm();
    const lyrics = within(form).getByLabelText(t("upload.form.lyrics"));
    fireEvent.change(lyrics, { target: { value: "그냥 가사" } });
    const text = within(form).getByLabelText(t("upload.form.kindText")) as HTMLInputElement;
    expect(text.checked).toBe(true);
    fireEvent.change(lyrics, { target: { value: "[00:01]이제 시간이 있다" } });
    const lrc = within(form).getByLabelText(t("upload.form.kindLrc")) as HTMLInputElement;
    expect(lrc.checked).toBe(true);
    fireEvent.click(text);
    fireEvent.change(lyrics, { target: { value: "[00:01]이제 시간이 있다\n[00:02]둘" } });
    expect(text.checked).toBe(true);

    chooseMp3(form, new File([new Uint8Array(8)], "s.mp3", { type: "audio/mpeg" }));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    await waitFor(() => expect(uploads.items()[0]?.lyricsKind).toBe("TEXT"));
  });

  it("loads lyrics from an .lrc file and guesses LRC", async () => {
    setup();
    const form = await openForm();
    const lrcFile = new File(["[ti:곡]\n[00:12.00]첫 줄"], "song.lrc", { type: "" });
    Object.defineProperty(lrcFile, "text", { value: async () => "[ti:곡]\n[00:12.00]첫 줄" });
    fireEvent.change(within(form).getByTestId("lyrics-file"), { target: { files: [lrcFile] } });
    await waitFor(() =>
      expect((within(form).getByLabelText(t("upload.form.lyrics")) as HTMLTextAreaElement).value).toBe("[ti:곡]\n[00:12.00]첫 줄"),
    );
    expect((within(form).getByLabelText(t("upload.form.kindLrc")) as HTMLInputElement).checked).toBe(true);
  });

  it.each([
    [409, "UPL-003", "upload.error.quota"],
    [400, "UPL-001", "upload.error.notMp3"],
    [400, "UPL-005", "upload.error.lyricsInvalid"],
    [413, "UPL-002", "upload.error.tooLarge"],
    [429, "COM-429", "upload.error.tooMany"],
  ] as const)("shows the server's %s %s", async (status, code, key) => {
    const { uploads } = setup();
    uploads.failNext(status, code);
    const form = await openForm();
    chooseMp3(form, new File([new Uint8Array(8)], "s.mp3", { type: "audio/mpeg" }));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    expect((await within(form).findByRole("alert")).textContent).toBe(t(key));
  });

  it("shows the upload progress while sending", async () => {
    setup();
    let release: () => void = () => {};
    server.use(
      http.post("*/api/uploads", async () => {
        await new Promise<void>((resolve) => {
          release = resolve;
        });
        return HttpResponse.json(
          { id: "u9", title: "s", durationMs: 1000, sizeBytes: 8, lyricsKind: "NONE", hasCover: false, coverUrl: null, createdAt: "" },
          { status: 201 },
        );
      }),
    );
    const form = await openForm();
    chooseMp3(form, new File([new Uint8Array(8)], "s.mp3", { type: "audio/mpeg" }));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    expect(await within(form).findByRole("progressbar", { name: t("upload.form.progress") })).toBeTruthy();
    release();
    expect(await screen.findByText(t("upload.form.done", { title: "s" }))).toBeTruthy();
  });

  it("deletes after the confirm dialog: gone from the list and from the queue", async () => {
    const playback = createPlaybackMock();
    const { requests } = setup({ uploads: [{ id: "u1", title: "지울 곡" }], onDeleted: (id) => playback.removeUpload(id) });
    server.use(...playback.handlers);
    await queueApi.add("public-1", { source: "UPLOAD", uploadId: "u1" });
    requests.length = 0;

    fireEvent.click(await screen.findByRole("button", { name: t("upload.removeLabel", { title: "지울 곡" }) }));
    const dialog = screen.getByRole("dialog", { name: t("upload.delete.title", { title: "지울 곡" }) });
    expect(within(dialog).getByText(t("upload.delete.body"))).toBeTruthy();
    expect(requests).toEqual([]);
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.delete.confirm") }));

    expect(await screen.findByText(t("upload.delete.done", { title: "지울 곡" }))).toBeTruthy();
    expect(requests).toEqual(["DELETE /api/uploads/u1"]);
    await waitFor(() => expect(screen.getByText(t("upload.empty"))).toBeTruthy());
    expect(playback.dto("studio:public-1").nowPlaying).toBeNull();
  });

  it("cancelling the confirm dialog keeps the upload", async () => {
    const { requests } = setup({ uploads: [{ id: "u1", title: "남길 곡" }] });
    fireEvent.click(await screen.findByRole("button", { name: t("upload.removeLabel", { title: "남길 곡" }) }));
    fireEvent.click(screen.getByRole("button", { name: t("upload.delete.cancel") }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(requests).toEqual([]);
  });

  it("edits the title and the lyrics (loaded first) with one PATCH", async () => {
    const { uploads, requests } = setup({
      uploads: [{ id: "u1", title: "옛 제목", lyricsKind: "LRC" }],
      lyrics: { u1: "[00:01]하나" },
    });

    fireEvent.click(await screen.findByRole("button", { name: t("upload.editLabel", { title: "옛 제목" }) }));
    const dialog = screen.getByRole("dialog");
    const lyrics = (await within(dialog).findByLabelText(t("upload.form.lyrics"))) as HTMLTextAreaElement;
    expect(lyrics.value).toBe("[00:01]하나");
    expect((within(dialog).getByLabelText(t("upload.form.kindLrc")) as HTMLInputElement).checked).toBe(true);
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 제목" } });
    fireEvent.click(within(dialog).getByLabelText(t("upload.form.kindText")));
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));

    expect(await screen.findByText(t("upload.editor.saved", { title: "옛 제목" }))).toBeTruthy();
    expect(requests).toEqual(["PATCH /api/uploads/u1"]);
    expect(uploads.items()[0]).toMatchObject({ title: "새 제목", lyricsKind: "TEXT" });
  });

  it("replaces the cover", async () => {
    const { uploads, requests } = setup({ uploads: [{ id: "u1", title: "곡" }] });
    fireEvent.click(await screen.findByRole("button", { name: t("upload.editLabel", { title: "곡" }) }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.coverReplace")), {
      target: { files: [new File([new Uint8Array(4)], "c.png", { type: "image/png" })] },
    });
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));
    await waitFor(() => expect(uploads.items()[0]?.hasCover).toBe(true));
    expect(requests).toEqual(["PUT /api/uploads/u1/cover"]);
  });

  it("refuses an empty title in the editor without sending", async () => {
    const { requests } = setup({ uploads: [{ id: "u1", title: "곡" }] });
    fireEvent.click(await screen.findByRole("button", { name: t("upload.editLabel", { title: "곡" }) }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.songTitle")), { target: { value: "  " } });
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));
    expect(within(dialog).getByRole("alert").textContent).toBe(t("upload.error.title"));
    expect(requests).toEqual([]);
  });

  it("refreshes the library after 취소 too (the server may have stored the file)", async () => {
    setup();
    let gets = 0;
    server.events.on("request:start", ({ request }) => {
      if (request.method === "GET" && new URL(request.url).pathname === "/api/me/uploads") gets += 1;
    });
    server.use(http.post("*/api/uploads", () => new Promise<never>(() => {})));
    const form = await openForm();
    chooseMp3(form, new File([new Uint8Array(8)], "s.mp3", { type: "audio/mpeg" }));
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));
    await within(form).findByRole("progressbar", { name: t("upload.form.progress") });
    const before = gets;
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.cancel") }));
    await waitFor(() => expect(gets).toBeGreaterThan(before));
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("the editor can't be closed while saving", async () => {
    setup({ uploads: [{ id: "u1", title: "곡" }] });
    let release: () => void = () => {};
    server.use(
      http.patch("*/api/uploads/:id", async () => {
        await new Promise<void>((resolve) => {
          release = resolve;
        });
        return HttpResponse.json({});
      }),
    );
    fireEvent.click(await screen.findByRole("button", { name: t("upload.editLabel", { title: "곡" }) }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 곡" } });
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));
    // The form's 닫기 is disabled; the modal's own close button and Escape are ignored.
    await waitFor(() =>
      expect(within(dialog).getAllByRole("button", { name: t("upload.editor.close") }).some((b) => (b as HTMLButtonElement).disabled)).toBe(true),
    );
    for (const b of within(dialog).getAllByRole("button", { name: t("upload.editor.close") })) fireEvent.click(b);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.getByRole("dialog")).toBeTruthy();
    release();
    expect(await screen.findByText(t("upload.editor.saved", { title: "곡" }))).toBeTruthy();
  });
});
