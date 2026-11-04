/**
 * `UploadDto` of the P2 contract (`GET /api/me/uploads`, `POST /api/uploads`): one mp3 in my library. Hand-written
 * until P2's OpenAPI entries land in `schema.d.ts`.
 */
export type Upload = {
  id: string;
  title: string;
  durationMs: number;
  sizeBytes: number;
  lyricsKind: "NONE" | "TEXT" | "LRC";
  hasCover: boolean;
  coverUrl: string | null;
  /** ISO instant. */
  createdAt: string;
};

/** `GET /api/me/uploads`: my uploads (newest first) and the quota (plan: 200 MB per person). */
export type MyUploads = { items: Upload[]; usedBytes: number; limitBytes: number };
