// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { EditUploadDialog, DeleteUploadDialog } from "@/features/my-uploads";
import { uploadsApi } from "@/shared/api/uploads";
import { libraryApi } from "@/shared/api/library";
import { t } from "@/shared/lib/i18n";
import { LibraryUploadDialog } from "./LibraryUploadDialog";
const folderId = "folder";
const upload = { id: "up", title: "Song", durationMs: 120000, sizeBytes: 100, hasCover: false, coverUrl: null, createdAt: "" };
afterEach(() => { cleanup(); vi.restoreAllMocks(); });
function setup(kind: "edit" | "delete" | "upload") {
  const close = vi.fn();
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    {kind === "edit" ? <EditUploadDialog upload={upload} onClose={close} onSaved={() => {}} /> : kind === "delete" ? <DeleteUploadDialog upload={upload} onClose={close} onDeleted={() => {}} /> : <LibraryUploadDialog folderId={folderId} onClose={close} onUploaded={() => {}} />}
  </QueryClientProvider>);
  return close;
}
it.each(["edit", "delete", "upload"] as const)("%s has exactly one dismiss, with Escape and backdrop preserved", kind => {
  const close = setup(kind);
  expect(screen.getAllByRole("button", { name: /^(닫기|취소)$/ })).toHaveLength(1);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(close).toHaveBeenCalledTimes(1);
  fireEvent.mouseDown(screen.getByTestId("modal-backdrop"));
  expect(close).toHaveBeenCalledTimes(2);
});
it("keeps cancel during upload and restores shell close during attachment and recovery", async () => {
  let finishUpload!: (value: typeof upload) => void;
  let failAttachment!: (reason: Error) => void;
  vi.spyOn(uploadsApi, "create").mockImplementation(() => new Promise(resolve => { finishUpload = resolve; }));
  vi.spyOn(libraryApi, "addUpload").mockImplementation(() => new Promise((_, reject) => { failAttachment = reject; }));
  const close = setup("upload");
  fireEvent.change(screen.getByLabelText(t("upload.form.file")), { target: { files: [new File(["mp3"], "song.mp3", { type: "audio/mpeg" })] } });
  fireEvent.click(screen.getByRole("button", { name: t("upload.form.submit") }));
  await screen.findByRole("progressbar");
  expect(screen.getAllByRole("button", { name: /^(닫기|취소)$/ })).toHaveLength(1);
  expect(screen.getByRole("button", { name: t("upload.form.cancel") })).toBeTruthy();
  finishUpload(upload);
  await waitFor(() => expect(failAttachment).toBeTypeOf("function"));
  expect(screen.getAllByRole("button", { name: /^(닫기|취소)$/ })).toHaveLength(1);
  expect(screen.getByRole("button", { name: t("common.close") })).toBeTruthy();
  failAttachment(new Error("attachment failed"));
  await screen.findByRole("alert");
  expect(screen.getAllByRole("button", { name: /^(닫기|취소)$/ })).toHaveLength(1);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(close).toHaveBeenCalledTimes(1);
});
