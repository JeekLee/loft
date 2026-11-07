import { isApiError } from "@/shared/api/http";

/** Plan: an mp3 is at most 20 MB = 20 × 1024 × 1024 bytes (UPL-002). */
export const MAX_MP3_BYTES = 20 * 1024 * 1024;
/** Plan: a cover is jpg / png / webp, at most 2 MB (UPL-007). */
export const MAX_COVER_BYTES = 2 * 1024 * 1024;
export const COVER_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;
export const TITLE_MAX = 100;

const MP3_TYPES = new Set(["audio/mpeg", "audio/mp3"]);

const codePoints = (text: string) => [...text].length;

export type UploadErrorKey =
  | "upload.error.notMp3"
  | "upload.error.tooLarge"
  | "upload.error.quota"
  | "upload.error.gone"
  | "upload.error.title"
  | "upload.error.cover"
  | "upload.error.storage"
  | "upload.error.tooMany"
  | "upload.error.generic";

/** Checked before sending (the server checks again, P2): `.mp3` or `audio/mpeg`, not empty, ≤ 20 MiB. */
export function checkMp3File(file: File): UploadErrorKey | null {
  const named = file.name.toLowerCase().endsWith(".mp3");
  if ((!named && !MP3_TYPES.has(file.type)) || file.size === 0) return "upload.error.notMp3";
  if (file.size > MAX_MP3_BYTES) return "upload.error.tooLarge";
  return null;
}

export function checkCoverFile(file: File): UploadErrorKey | null {
  return (COVER_TYPES as readonly string[]).includes(file.type) && file.size <= MAX_COVER_BYTES ? null : "upload.error.cover";
}

/** Empty is fine on upload (the server takes the ID3 title or the file name). */
export function checkTitle(title: string): UploadErrorKey | null {
  return codePoints(title.trim()) > TITLE_MAX ? "upload.error.title" : null;
}

/** `57MB`, `4.3MB` (MiB, as the quota is counted). */
export function formatMegabytes(bytes: number): string {
  const mb = bytes / (1024 * 1024);
  const shown = mb < 10 ? Math.round(mb * 10) / 10 : Math.round(mb);
  return `${shown}MB`;
}

const byCode: Record<string, UploadErrorKey> = {
  "UPL-001": "upload.error.notMp3",
  "UPL-002": "upload.error.tooLarge",
  "UPL-003": "upload.error.quota",
  "UPL-004": "upload.error.gone",
  "UPL-006": "upload.error.title",
  "UPL-007": "upload.error.cover",
  "UPL-008": "upload.error.storage",
  "COM-429": "upload.error.tooMany",
};

/** The i18n key for a failed upload call (plan error table; a 413 from a proxy is the size limit too). */
export function uploadErrorKey(error: unknown): UploadErrorKey {
  if (isApiError(error, 429)) return "upload.error.tooMany";
  if (isApiError(error) && error.code !== null && error.code in byCode) return byCode[error.code]!;
  if (isApiError(error, 413)) return "upload.error.tooLarge";
  return "upload.error.generic";
}
