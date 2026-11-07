import { isApiError } from "@/shared/api/http";
/** LIB codes map by code until B1 finalizes their names; unknown codes retain a local fallback. */
export function libraryErrorKey(error: unknown) {
  const codes = { "LIB-001": "library.error.LIB-001", "LIB-002": "library.error.LIB-002", "LIB-003": "library.error.LIB-003", "LIB-004": "library.error.LIB-004", "LIB-005": "library.error.LIB-005", "LIB-006": "library.error.LIB-006", "LIB-007": "library.error.LIB-007", "LIB-008": "library.error.LIB-008", "LIB-009": "library.error.LIB-009", "LIB-010": "library.error.LIB-010" } as const;
  if (isApiError(error) && error.code && error.code in codes) return codes[error.code as keyof typeof codes];
  const playbackCodes = { "PLY-003": "playback.error.badDuration", "PLY-004": "playback.error.queueFull", "PLY-005": "playback.error.notInside", "PLY-006": "playback.error.forbidden", "PLY-007": "playback.error.gone", "PLY-013": "playback.error.uploadGone", "PLY-015": "playback.soundcloud.unavailable", "COM-429": "playback.error.tooMany" } as const;
  if (isApiError(error, 429)) return "playback.error.tooMany";
  if (isApiError(error) && error.code && error.code in playbackCodes) return playbackCodes[error.code as keyof typeof playbackCodes];
  if (isApiError(error) && error.code === "PLY-014") return "playback.soundcloud.invalid";
  return "library.error.generic";
}
