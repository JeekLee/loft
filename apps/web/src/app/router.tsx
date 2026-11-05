import { createBrowserRouter, Navigate, type RouteObject } from "react-router";

import { AuthGuard, type GuardAccess } from "@/features/auth-guard";
import { AdminPage } from "@/pages/admin";
import { LoginPage } from "@/pages/login";
import { OnboardingPage } from "@/pages/onboarding";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";

import { WorldSettingsRoute } from "./WorldSettingsRoute";

/** A layout route that lets its children through only for viewers with this access. */
function guarded(access: GuardAccess, children: RouteObject[]): RouteObject {
  return { element: <AuthGuard access={access} />, children };
}

/** Every screen sits behind a client-side guard (the server guards only `/api/**` and `/ws`). */
export const routes: RouteObject[] = [
  guarded("guest", [{ path: routePaths.login, element: <LoginPage /> }]),
  guarded("onboarding", [{ path: routePaths.onboarding, element: <OnboardingPage /> }]),
  guarded("member", [
    { element: <WorldSettingsRoute />, children: [
      { path: routePaths.home, element: null },
      { path: routePaths.settings, element: null },
    ] },
  ]),
  // Absent while the flag is off: /admin then falls to the * redirect (rule 11).
  ...(features.studios ? [guarded("admin", [{ path: routePaths.admin, element: <AdminPage /> }])] : []),
  { path: "*", element: <Navigate to={routePaths.home} replace /> },
];

export function createAppRouter() {
  return createBrowserRouter(routes);
}
