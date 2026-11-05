import { isApiError } from "@/shared/api/http";

const byCode = {
  "PLY-001": "playback.error.notYouTube",
  "PLY-002": "playback.error.unplayableVideo",
  "PLY-003": "playback.error.badDuration",
  "PLY-004": "playback.error.queueFull",
  "PLY-005": "playback.error.notInside",
  "PLY-006": "playback.error.forbidden",
  "PLY-007": "playback.error.gone",
  "PLY-009": "playback.error.badDelay",
  "PLY-011": "playback.error.youtubeDown",
  "PLY-012": "playback.error.notUpload",
  "PLY-014": "playback.soundcloud.invalid",
  "PLY-015": "playback.soundcloud.unavailable",
  "PLY-013": "playback.error.uploadGone",
  "COM-429": "playback.error.tooMany",
} as const;

export type PlaybackErrorKey = (typeof byCode)[keyof typeof byCode] | "playback.error.generic";

/** The i18n key for a failed queue call (add, delete, move, skip, D, hall playlist; plan error table, 429 → "잠시 후 다시 시도해 주세요"). */
export function playbackErrorKey(error: unknown): PlaybackErrorKey {
  if (isApiError(error, 429)) return "playback.error.tooMany";
  if (isApiError(error) && error.code !== null && error.code in byCode) return byCode[error.code as keyof typeof byCode];
  return "playback.error.generic";
}
