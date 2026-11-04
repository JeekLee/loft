/** SPA routes (client-side; the server guards only `/api/**` and `/ws`). */
export const routePaths = {
  login: "/login",
  onboarding: "/onboarding",
  home: "/",
  settings: "/settings",
} as const;

/** Server-side Google sign-in entry (Spring Security OAuth2 Login). A full-page navigation, not a fetch. */
export const googleSignInPath = "/oauth2/authorization/google";
