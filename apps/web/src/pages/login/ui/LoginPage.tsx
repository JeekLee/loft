import { useSearchParams } from "react-router";

import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";

import { GoogleSignInButton } from "./GoogleSignInButton";

type LoginError = "accessDenied" | "failed";

/**
 * Spring Security sends a failed login to `/login?error=<OAuth2 error code>` (ruling R16), or a
 * bare `/login?error`. Google answers both "cancelled" and "not a test user" (the OAuth app is
 * in Testing) with `access_denied`, so those share a message.
 */
function loginError(params: URLSearchParams): LoginError | null {
  if (!params.has("error")) return null;
  return params.get("error") === "access_denied" ? "accessDenied" : "failed";
}

export function LoginPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const error = loginError(params);

  return (
    <main className="hero-glow flex min-h-full flex-col items-center justify-center gap-10 bg-bg px-6 py-16 text-center">
      <div className="flex flex-col items-center gap-5">
        <Wordmark />
        <p className="text-base text-text-muted">{t("app.tagline")}</p>
      </div>
      {error !== null ? (
        <div role="alert" className="flex max-w-sm flex-col gap-1 rounded-lg border border-danger bg-surface px-5 py-4 text-left">
          <p className="text-sm font-semibold text-danger">{t(`login.error.${error}.title`)}</p>
          <p className="text-sm text-text-muted">{t(`login.error.${error}.body`)}</p>
        </div>
      ) : null}
      <GoogleSignInButton />
    </main>
  );
}
