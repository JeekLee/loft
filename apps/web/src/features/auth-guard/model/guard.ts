import { isOnboarded, type Viewer } from "@/entities/viewer";
import { routePaths } from "@/shared/config/routes";

/**
 * - `guest`: `/login`, only for logged-out visitors.
 * - `onboarding`: `/onboarding`, only for a logged-in viewer still on the nickname or avatar step.
 * - `member`: everything else, only for an onboarded viewer (nickname and avatar set).
 */
export type GuardAccess = "guest" | "onboarding" | "member";

/** Where a viewer must go instead of a route with this access, or `null` to let them in. */
export function guardRedirect(access: GuardAccess, viewer: Viewer | null): string | null {
  const home = isOnboarded(viewer) ? routePaths.home : routePaths.onboarding;
  switch (access) {
    case "guest":
      return viewer === null ? null : home;
    case "onboarding":
      if (viewer === null) return routePaths.login;
      return isOnboarded(viewer) ? routePaths.home : null;
    case "member":
      if (viewer === null) return routePaths.login;
      return isOnboarded(viewer) ? null : routePaths.onboarding;
  }
}
