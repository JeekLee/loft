import { isApiError } from "@/shared/api/http";

/**
 * The i18n key for a failed block/unblock/report call: 429 `COM-429` → "잠시 후 다시 시도해 주세요" (ruling R11,
 * plan default), 404 `MOD-002` → the person is gone, 409 `MOD-003` → the 200 limit, anything else → generic.
 */
export function moderationErrorKey(error: unknown) {
  if (isApiError(error, 429)) return "moderation.error.tooMany" as const;
  if (isApiError(error, 404)) return "moderation.error.gone" as const;
  if (isApiError(error, 409) && error.code === "MOD-003") return "moderation.error.blockLimit" as const;
  return "moderation.error.generic" as const;
}
