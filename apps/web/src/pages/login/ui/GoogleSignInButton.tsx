import { googleSignInPath } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";

import googleLogo from "./google-g.svg";

/**
 * Google's "Continue with Google" button, light theme, pill shape
 * (https://developers.google.com/identity/branding-guidelines): standard G logo unchanged,
 * white fill, #747775 1px stroke, #1F1F1F text, 40px high, 12px/10px/12px spacing.
 * A plain link: Spring Security's OAuth2 login needs a full-page navigation, not a fetch.
 */
export function GoogleSignInButton() {
  const { t } = useTranslation();

  return (
    <a
      href={googleSignInPath}
      className="inline-flex h-10 items-center gap-2.5 rounded-full border border-google-stroke bg-google-fill px-3 text-sm font-medium text-google-text"
    >
      <img src={googleLogo} alt="" width={20} height={20} className="h-5 w-5" />
      <span className="pr-0.5">{t("login.continueWithGoogle")}</span>
    </a>
  );
}
