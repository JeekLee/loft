import { features } from "./features";

/** SPA routes (client-side; the server guards only `/api/**` and `/ws`). */
export const routePaths = {
  login: "/login",
  onboarding: "/onboarding",
  home: "/",
  settings: "/settings",
  /** ADMIN only (M4): studio applications, allocated studios, reports. */
  admin: "/admin",
} as const;

/** Server-side Google sign-in entry (Spring Security OAuth2 Login). A full-page navigation, not a fetch. */
export const googleSignInPath = "/oauth2/authorization/google";

/** Notices `/login?notice=...` can show (besides Spring's `?error`). */
export const loginNotices = ["delete-session-expired"] as const;
export type LoginNotice = (typeof loginNotices)[number];

export function loginNoticePath(notice: LoginNotice): string {
  return `${routePaths.login}?notice=${notice}`;
}

/** Shareable system-settings tab address. */
export function settingsTabPath(tab: string): string {
  const activeTab = tab === "studio" || tab === "perform" ? (features.perform ? "perform" : "profile") : tab;
  return `${routePaths.settings}?${new URLSearchParams({ tab: activeTab })}`;
}
