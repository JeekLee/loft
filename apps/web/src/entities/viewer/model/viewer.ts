import type { components } from "@/shared/api/http";

/**
 * The logged-in user, `GET /api/me` (plan "REST 계약"). Generated from the server's OpenAPI document
 * (`pnpm --filter @loft/web gen:api`), so a contract change is a compile error here.
 * `nickname: null` = not onboarded yet.
 */
export type Viewer = components["schemas"]["Viewer"];

/** `name`, 4-digit `tag` (`0000`–`9999`) and `display` = `name#tag`, e.g. `루나#1234`. */
export type ViewerNickname = components["schemas"]["ViewerNickname"];

/** Server role of a user. */
export type Role = Viewer["role"];

export function isOnboarded(viewer: Viewer | null | undefined): viewer is Viewer & { nickname: ViewerNickname } {
  return viewer != null && viewer.nickname !== null;
}
