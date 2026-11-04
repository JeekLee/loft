import { http, type HttpHandler, HttpResponse } from "msw";

/** `UploadDto` of the P2 contract (hand-written until P2's OpenAPI entries land in `schema.d.ts`). */
export type UploadItemDto = {
  id: string;
  title: string;
  durationMs: number;
  sizeBytes: number;
  lyricsKind: "NONE" | "TEXT" | "LRC";
  hasCover: boolean;
  coverUrl: string | null;
  createdAt: string;
};

export type UploadMockOptions = { uploads?: Partial<UploadItemDto>[] };

export type UploadMock = { handlers: HttpHandler[]; items(): UploadItemDto[] };

/** Plan: 200 MB per person. */
export const UPLOAD_LIMIT_BYTES = 200 * 1024 * 1024;

/**
 * Fake of the P2 upload library for the add dialog's "내 업로드" tab (P8): `GET /api/me/uploads` →
 * `{items, usedBytes, limitBytes}`, newest first. P9 adds upload, edit and delete.
 */
export function createUploadMock(options: UploadMockOptions = {}): UploadMock {
  const items: UploadItemDto[] = (options.uploads ?? []).map((over, i) => ({
    id: `upload-${i + 1}`,
    title: `업로드 ${i + 1}`,
    durationMs: 180_000,
    sizeBytes: 4 * 1024 * 1024,
    lyricsKind: "NONE",
    hasCover: false,
    coverUrl: null,
    createdAt: "2026-11-05T00:00:00Z",
    ...over,
  }));
  return {
    handlers: [
      http.get("*/api/me/uploads", () =>
        HttpResponse.json({
          items,
          usedBytes: items.reduce((sum, item) => sum + item.sizeBytes, 0),
          limitBytes: UPLOAD_LIMIT_BYTES,
        }),
      ),
    ],
    items: () => items,
  };
}
