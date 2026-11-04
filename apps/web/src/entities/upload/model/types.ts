import type { UploadDto } from "@/shared/api/uploads";

/** One mp3 in my library: `UploadDto` of the P2 contract (`GET /api/me/uploads`, `POST /api/uploads`). */
export type Upload = UploadDto;

/** `GET /api/me/uploads`: my uploads (newest first) and the quota (plan: 200 MB per person). */
export type MyUploads = { items: Upload[]; usedBytes: number; limitBytes: number };
