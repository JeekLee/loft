import { isApiError } from "@/shared/api/http";
import type { LyricsKindDto } from "@/shared/api/uploads";

/** Plan: an mp3 is at most 20 MB = 20 × 1024 × 1024 bytes (UPL-002). */
export const MAX_MP3_BYTES = 20 * 1024 * 1024;
/** Plan: a cover is jpg / png / webp, at most 2 MB (UPL-007). */
export const MAX_COVER_BYTES = 2 * 1024 * 1024;
export const COVER_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;
/** Ruling R14: title 1–100 code points, lyrics ≤ 10,000. */
export const TITLE_MAX = 100;
export const LYRICS_MAX = 10_000;

const MP3_TYPES = new Set(["audio/mpeg", "audio/mp3"]);
/** A time tag at the start of a line: `[mm:ss]`, `[mm:ss.xx]` (also `[mm:ss:xx]`); the same pattern as P2's `Lyrics`. */
const LRC_TIME_LINE = /^\s*\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\]/mu;

const codePoints = (text: string) => [...text].length;

export type UploadErrorKey =
  | "upload.error.notMp3"
  | "upload.error.tooLarge"
  | "upload.error.quota"
  | "upload.error.gone"
  | "upload.error.lyrics"
  | "upload.error.lyricsInvalid"
  | "upload.error.lrcWithoutTimes"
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

export function checkLyrics(text: string, kind: LyricsKindDto): UploadErrorKey | null {
  if (codePoints(text) > LYRICS_MAX) return "upload.error.lyrics";
  if (kind === "LRC" && !LRC_TIME_LINE.test(text)) return "upload.error.lrcWithoutTimes";
  return null;
}

/** The guess the form starts from (the user can switch): a `[mm:ss(.xx)]` line → LRC, any other text → TEXT. */
export function detectLyricsKind(text: string): LyricsKindDto {
  if (text.trim() === "") return "NONE";
  return LRC_TIME_LINE.test(text) ? "LRC" : "TEXT";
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
  "UPL-005": "upload.error.lyricsInvalid",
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
