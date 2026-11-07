import { http, type HttpHandler, HttpResponse } from "msw";

import { errorBody } from "./identity";
import { fieldOf, type MultipartPart, readMultipart } from "./multipart";

/** `UploadDto` of the P2 contract (hand-written until P2's OpenAPI entries land in `schema.d.ts`). */
export type UploadItemDto = {
  id: string;
  title: string;
  durationMs: number;
  sizeBytes: number;
  hasCover: boolean;
  coverUrl: string | null;
  createdAt: string;
};

export type UploadMockOptions = {
  uploads?: Partial<UploadItemDto>[];
  /** After a delete (e.g. the playback mock's `removeUpload`: its queue and hall items go too, plan P2). */
  onDeleted?: (uploadId: string) => void;
  now?: () => number;
};

export type UploadMock = {
  handlers: HttpHandler[];
  /** The library, newest first (mutable: tests may edit it). */
  items(): UploadItemDto[];
  /** The next upload request (POST, PATCH, cover, DELETE) fails with this error. */
  failNext(status: number, code: string): void;
};

/** Plan: 200 MB per person. */
export const UPLOAD_LIMIT_BYTES = 200 * 1024 * 1024;
/** Under jsdom the XHR body loses the file's bytes; such a file counts as 4 MB. */
const FALLBACK_SIZE = 4 * 1024 * 1024;
const COVER_TYPES = new Set(["image/jpeg", "image/png", "image/webp"]);

/**
 * Fake of the upload library: list, upload, edit, replace cover and delete.
 * Checks mp3 type, quota, ownership,
 * UPL-006 (title 1–100), UPL-007 (cover type / 2 MB) — and `failNext` gives any other (UPL-002 413, UPL-008, COM-429).
 */
export function createUploadMock(options: UploadMockOptions = {}): UploadMock {
  const now = options.now ?? (() => Date.now());
  const items: UploadItemDto[] = (options.uploads ?? []).map((over, i) => ({
    id: `upload-${i + 1}`,
    title: `업로드 ${i + 1}`,
    durationMs: 180_000,
    sizeBytes: 4 * 1024 * 1024,
    hasCover: false,
    coverUrl: null,
    createdAt: "2026-11-05T00:00:00Z",
    ...over,
  }));
  let nextId = items.length + 1;
  let failure: { status: number; code: string } | null = null;

  const fail = (status: number, code: string) => HttpResponse.json(errorBody(code), { status });
  const used = () => items.reduce((sum, item) => sum + item.sizeBytes, 0);
  const takeFailure = () => {
    const f = failure;
    failure = null;
    return f ? fail(f.status, f.code) : null;
  };
  const checkTitle = (title: string | undefined) => {
    if (title === undefined) return null;
    const length = [...title.trim()].length;
    return length < 1 || length > 100 ? fail(400, "UPL-006") : null;
  };
  const checkCover = (cover: MultipartPart | undefined) =>
    cover?.kind === "file" && (!COVER_TYPES.has(cover.type) || cover.size > 2 * 1024 * 1024) ? fail(400, "UPL-007") : null;
  const coverUrl = (id: string) => `/mock-media/covers/${id}.png`;
  const find = (id: unknown) => items.find((item) => item.id === String(id));

  return {
    handlers: [
      http.get("*/api/me/uploads", () => HttpResponse.json({ items, usedBytes: used(), limitBytes: UPLOAD_LIMIT_BYTES })),
      http.post("*/api/uploads", async ({ request }) => {
        const failed = takeFailure();
        if (failed) return failed;
        const parts = await readMultipart(request);
        const file = parts.get("file");
        if (file?.kind !== "file" || (file.type !== "audio/mpeg" && !file.filename.toLowerCase().endsWith(".mp3"))) {
          return fail(400, "UPL-001");
        }
        const sizeBytes = file.size > 0 ? file.size : FALLBACK_SIZE;
        const title = fieldOf(parts, "title");
        const cover = parts.get("cover");
        const invalid = checkTitle(title) ?? checkCover(cover);
        if (invalid) return invalid;
        if (used() + sizeBytes > UPLOAD_LIMIT_BYTES) return fail(409, "UPL-003");
        const id = `upload-${nextId++}`;
        const item: UploadItemDto = {
          id,
          title: title?.trim() || file.filename.replace(/\.mp3$/iu, "") || "새 업로드",
          durationMs: 180_000,
          sizeBytes,
          hasCover: cover?.kind === "file",
          coverUrl: cover?.kind === "file" ? coverUrl(id) : null,
          createdAt: new Date(now()).toISOString(),
        };
        items.unshift(item);
        return HttpResponse.json(item, { status: 201 });
      }),
      http.patch("*/api/uploads/:id", async ({ params, request }) => {
        const failed = takeFailure();
        if (failed) return failed;
        const item = find(params.id);
        if (!item) return fail(404, "UPL-004");
        const patch = (await request.json()) as { title?: string };
        const invalid = checkTitle(patch.title);
        if (invalid) return invalid;
        if (patch.title !== undefined) item.title = patch.title.trim();
        return HttpResponse.json(item);
      }),
      http.put("*/api/uploads/:id/cover", async ({ params, request }) => {
        const failed = takeFailure();
        if (failed) return failed;
        const item = find(params.id);
        if (!item) return fail(404, "UPL-004");
        const cover = (await readMultipart(request)).get("cover");
        if (cover?.kind !== "file") return fail(400, "UPL-007");
        const invalid = checkCover(cover);
        if (invalid) return invalid;
        item.hasCover = true;
        item.coverUrl = coverUrl(item.id);
        return HttpResponse.json(item);
      }),
      http.delete("*/api/uploads/:id", ({ params }) => {
        const failed = takeFailure();
        if (failed) return failed;
        const index = items.findIndex((item) => item.id === String(params.id));
        if (index < 0) return fail(404, "UPL-004");
        items.splice(index, 1);
        options.onDeleted?.(String(params.id));
        return new HttpResponse(null, { status: 204 });
      }),
    ],
    items: () => items,
    failNext(status, code) {
      failure = { status, code };
    },
  };
}
