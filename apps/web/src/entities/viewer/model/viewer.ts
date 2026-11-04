import type { components } from "@/shared/api/http";

/**
 * The logged-in user, `GET /api/me` (plan "REST 계약"). Generated from the server's OpenAPI document
 * (`pnpm --filter @loft/web gen:api`), so a contract change is a compile error here.
 * `onboarding` is the next step: `NICKNAME`, then `AVATAR`, then `COMPLETE` (M2 W4).
 */
export type Viewer = components["schemas"]["Viewer"];

/** `name`, 4-digit `tag` (`0000`–`9999`) and `display` = `name#tag`, e.g. `루나#1234`. */
export type ViewerNickname = components["schemas"]["ViewerNickname"];

/** Server role of a user. */
export type Role = Viewer["role"];

/** The look: one manifest option id per axis. */
export type ViewerAvatar = components["schemas"]["ViewerAvatar"];

/** Onboarding step the viewer is on (`COMPLETE` when done). */
export type OnboardingStep = Viewer["onboarding"];

/**
 * Nickname and avatar both set: the server lets this viewer open `/ws` and use the app. A nickname alone
 * (every M1 user, P10) is not enough.
 */
export function isOnboarded(
  viewer: Viewer | null | undefined,
): viewer is Viewer & { nickname: ViewerNickname; avatar: ViewerAvatar; onboarding: "COMPLETE" } {
  return viewer != null && viewer.onboarding === "COMPLETE" && viewer.nickname !== null && viewer.avatar !== null;
}
