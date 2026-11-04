import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useNavigate } from "react-router";

import { DisplayName, setViewer, type Viewer } from "@/entities/viewer";
import { NicknameForm } from "@/features/nickname-form";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

/**
 * First login: pick a name, see the `이름#1234` the server assigned, then enter.
 * The viewer cache is updated only on "enter": updating it on save would let the
 * onboarding guard redirect to `/` before the assigned tag is shown.
 */
export function OnboardingPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [saved, setSaved] = useState<Viewer | null>(null);

  const enter = (viewer: Viewer) => {
    setViewer(queryClient, viewer);
    void navigate(routePaths.home, { replace: true });
  };

  return (
    <main className="flex min-h-full items-center justify-center bg-bg px-6 py-16">
      <section className="flex w-full max-w-md flex-col gap-6 rounded-lg border border-border bg-surface p-8">
        <div className="flex flex-col gap-2">
          <h1 className="font-pixel text-xl text-text">{t("onboarding.title")}</h1>
          <p className="text-sm text-text-muted">{t("onboarding.description")}</p>
        </div>
        {saved?.nickname ? (
          <div className="flex flex-col items-start gap-4">
            <p className="text-sm font-semibold text-text">{t("onboarding.saved.lead")}</p>
            <DisplayName nickname={saved.nickname} variant="chip" size="lg" />
            <p className="text-sm text-text-muted">{t("onboarding.saved.hint")}</p>
            <button type="button" autoFocus onClick={() => enter(saved)} className={buttonClass("primary")}>
              {t("onboarding.saved.enter")}
            </button>
          </div>
        ) : (
          <NicknameForm submitLabel={t("onboarding.submit")} onSaved={setSaved} />
        )}
      </section>
    </main>
  );
}
