import { useSearchParams } from "react-router";

import { type LoginNotice, loginNotices } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";

import { GoogleSignInButton } from "./GoogleSignInButton";

type LoginMessage = "accessDenied" | "failed" | "deleteSessionExpired";

const noticeMessages: Record<LoginNotice, LoginMessage> = {
  "delete-session-expired": "deleteSessionExpired",
};

function isLoginNotice(value: string | null): value is LoginNotice {
  return (loginNotices as readonly (string | null)[]).includes(value);
}

/**
 * Spring Security sends a failed login to `/login?error=<OAuth2 error code>` (ruling R16), or a
 * bare `/login?error`. Google answers both "cancelled" and "not a test user" (the OAuth app is
 * in Testing) with `access_denied`, so those share a message.
 */
function loginError(params: URLSearchParams): LoginMessage | null {
  if (!params.has("error")) return null;
  return params.get("error") === "access_denied" ? "accessDenied" : "failed";
}

/** App-made notices, e.g. a deletion that did not happen because the session had ended. */
function loginNotice(params: URLSearchParams): LoginMessage | null {
  const notice = params.get("notice");
  return isLoginNotice(notice) ? noticeMessages[notice] : null;
}

const messageKeys = {
  accessDenied: { title: "login.error.accessDenied.title", body: "login.error.accessDenied.body" },
  failed: { title: "login.error.failed.title", body: "login.error.failed.body" },
  deleteSessionExpired: {
    title: "login.notice.deleteSessionExpired.title",
    body: "login.notice.deleteSessionExpired.body",
  },
} as const;

export function LoginPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const message = loginError(params) ?? loginNotice(params);

  return (
    <main className="hero-glow flex min-h-full flex-col items-center justify-center gap-10 bg-bg px-6 py-16 text-center">
      <div className="flex flex-col items-center gap-5">
        <Wordmark />
        <p className="text-base text-text-muted">{t("app.tagline")}</p>
      </div>
      {message !== null ? (
        <div role="alert" className="flex max-w-sm flex-col gap-1 rounded-lg border border-danger bg-surface px-5 py-4 text-left">
          <p className="text-sm font-semibold text-danger">{t(messageKeys[message].title)}</p>
          <p className="text-sm text-text-muted">{t(messageKeys[message].body)}</p>
        </div>
      ) : null}
      <GoogleSignInButton />
    </main>
  );
}
