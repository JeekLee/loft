// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { queueApi } from "@/shared/api/playback";
import { createPlaybackMock, createUploadMock, type UploadMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { InventorySongs } from "./InventorySongs";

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
      <InventorySongs studioId={null} />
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

describe("inventory 내 노래", () => {
  it("shows bag weight and song length and size", async () => {
    setup({ uploads: [{ title: "첫 곡", durationMs: 83_000, sizeBytes: 57 * MB }] });
    expect(await screen.findByText("57 / 200 MB")).toBeTruthy();
    const bar = screen.getByRole("progressbar", { name: t("inventory.weight") });
    expect(bar.getAttribute("value")).toBe(String(57 * MB));
    expect(bar.getAttribute("max")).toBe(String(200 * MB));
    const list = screen.getByRole("listbox", { name: t("upload.listLabel") });
    expect(within(list).getByText("첫 곡")).toBeTruthy();
    expect(within(list).getByRole("option").getAttribute("aria-label")).toContain("1:23 · 57MB");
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

  it("uploads with a title, then lists it first", async () => {
    const { uploads, requests } = setup({ uploads: [{ title: "옛 곡" }] });
    const form = await openForm();
    chooseMp3(form, new File([new Uint8Array(64)], "song.mp3", { type: "audio/mpeg" }));
    fireEvent.change(within(form).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 곡" } });
    fireEvent.click(within(form).getByRole("button", { name: t("upload.form.submit") }));

    expect(await screen.findByText(t("upload.form.done", { title: "새 곡" }))).toBeTruthy();
    expect(requests).toEqual(["POST /api/uploads"]);
    expect(uploads.items()[0]).toMatchObject({ title: "새 곡" });
    await waitFor(() => {
      const titles = within(screen.getByRole("listbox", { name: t("upload.listLabel") }))
        .getAllByRole("option")
        .map((li) => li.textContent);
      expect(titles[0]).toContain("새 곡");
      expect(titles[1]).toContain("옛 곡");
    });
    expect(screen.queryByRole("form", { name: t("upload.form.title") })).toBeNull();
  });

  it.each([
    [409, "UPL-003", "upload.error.quota"],
    [400, "UPL-001", "upload.error.notMp3"],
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
          { id: "u9", title: "s", durationMs: 1000, sizeBytes: 8, hasCover: false, coverUrl: null, createdAt: "" },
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

    fireEvent.click(await screen.findByRole("button", { name: t("upload.remove") }));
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
    fireEvent.click(await screen.findByRole("button", { name: t("upload.remove") }));
    fireEvent.click(screen.getByRole("button", { name: t("upload.delete.cancel") }));
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(requests).toEqual([]);
  });

  it("edits the title with one PATCH", async () => {
    const { uploads, requests } = setup({
      uploads: [{ id: "u1", title: "옛 제목" }],
    });

    fireEvent.click(await screen.findByRole("button", { name: t("inventory.edit") }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 제목" } });
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));

    expect(await screen.findByText(t("upload.editor.saved", { title: "옛 제목" }))).toBeTruthy();
    expect(requests).toEqual(["PATCH /api/uploads/u1"]);
    expect(uploads.items()[0]).toMatchObject({ title: "새 제목" });
  });

  it("replaces the cover", async () => {
    const { uploads, requests } = setup({ uploads: [{ id: "u1", title: "곡" }] });
    fireEvent.click(await screen.findByRole("button", { name: t("inventory.edit") }));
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
    fireEvent.click(await screen.findByRole("button", { name: t("inventory.edit") }));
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
    fireEvent.click(await screen.findByRole("button", { name: t("inventory.edit") }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(t("upload.form.songTitle")), { target: { value: "새 곡" } });
    fireEvent.click(within(dialog).getByRole("button", { name: t("upload.editor.save") }));
    expect(within(dialog).getAllByRole("button", { name: t("upload.editor.close") })).toHaveLength(1);
    // The sole form dismiss stays visible but disabled; Escape is ignored while saving.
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
