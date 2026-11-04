/** Server role of a user. */
export type Role = "USER" | "ADMIN";

export type ViewerNickname = {
  name: string;
  /** 4 digits, `0000`–`9999`. */
  tag: string;
  /** `name#tag`, e.g. `루나#1234`. */
  display: string;
};

/**
 * The logged-in user, `GET /api/me` (plan "REST 계약"). Hand-written; U4 checks the
 * OpenAPI-generated type against it. `nickname: null` = not onboarded yet.
 */
export type Viewer = {
  id: string;
  email: string;
  role: Role;
  nickname: ViewerNickname | null;
};

export function isOnboarded(viewer: Viewer | null | undefined): viewer is Viewer & { nickname: ViewerNickname } {
  return viewer != null && viewer.nickname !== null;
}
