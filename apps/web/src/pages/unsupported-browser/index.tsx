import { I18nextProvider } from "react-i18next";

import { i18n, useTranslation } from "@/shared/lib/i18n";

function Notice() {
  const { t } = useTranslation();
  return (
    <main className="hero-glow flex min-h-full flex-col items-center justify-center gap-10 bg-bg px-6 py-16 text-center">
      <span className="text-2xl font-semibold text-text">{t("app.name")}</span>
      <div className="flex max-w-lg flex-col gap-4">
        <h1 className="text-2xl font-semibold text-text">{t("browserSupport.title")}</h1>
        <p className="text-base text-text-muted">{t("browserSupport.description")}</p>
      </div>
    </main>
  );
}

/** Only local translations and presentation; never mounts application sessions. */
export function UnsupportedBrowserPage() {
  return (
    <I18nextProvider i18n={i18n}>
      <Notice />
    </I18nextProvider>
  );
}
