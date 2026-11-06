import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { DisplayName, setViewer, useViewer, type Viewer } from "@/entities/viewer";
import { AvatarEditor } from "@/features/avatar-editor";
import { NicknameForm } from "@/features/nickname-form";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

/**
 * First login, two steps (M2: nickname, then avatar):
 * 1. pick a name and see the `이름#1234` the server assigned. The viewer cache is updated only on "next":
 *    updating it on save would switch to the avatar step before the assigned tag is shown.
 * 2. dress the avatar. Saving completes onboarding; the cached viewer becomes `COMPLETE` and the onboarding
 *    guard sends the browser home. A viewer who already has a nickname (e.g. every M1 user) starts here.
 */
export function OnboardingPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { data: viewer } = useViewer();
  const [saved, setSaved] = useState<Viewer | null>(null);

  // The avatar step needs the nickname (the server's order); with `saved` set the tag is still being shown.
  const avatarStepNickname = saved === null && viewer?.onboarding === "AVATAR" ? viewer.nickname : null;
  const avatarStep = avatarStepNickname !== null;

  return (
    <main className="flex min-h-full items-center justify-center bg-bg px-4 py-10 sm:px-6 sm:py-16">
      <section
        className={`flex w-full flex-col gap-6 rounded-lg border border-border bg-surface p-5 sm:p-8 ${avatarStep ? "max-w-2xl" : "max-w-md"}`}
      >
        {avatarStepNickname !== null ? (
          <>
            <div className="flex flex-col gap-2">
              <h1 className="font-sans font-semibold text-xl text-text">{t("onboarding.avatar.title")}</h1>
              <p className="text-sm text-text-muted">{t("onboarding.avatar.description")}</p>
              <div>
                <DisplayName nickname={avatarStepNickname} variant="chip" />
              </div>
            </div>
            <AvatarEditor
              initial={null}
              submitLabel={t("onboarding.avatar.submit")}
              onSaved={(next) => setViewer(queryClient, next)}
            />
          </>
        ) : (
          <>
            <div className="flex flex-col gap-2">
              <h1 className="font-sans font-semibold text-xl text-text">{t("onboarding.title")}</h1>
              <p className="text-sm text-text-muted">{t("onboarding.description")}</p>
            </div>
            {saved?.nickname ? (
              <div className="flex flex-col items-start gap-4">
                <p className="text-sm font-semibold text-text">{t("onboarding.saved.lead")}</p>
                <DisplayName nickname={saved.nickname} variant="chip" size="lg" />
                <p className="text-sm text-text-muted">{t("onboarding.saved.hint")}</p>
                <button
                  type="button"
                  autoFocus
                  onClick={() => {
                    setViewer(queryClient, saved);
                    setSaved(null);
                  }}
                  className={buttonClass("primary")}
                >
                  {t("onboarding.saved.next")}
                </button>
              </div>
            ) : (
              <NicknameForm submitLabel={t("onboarding.submit")} onSaved={setSaved} />
            )}
          </>
        )}
      </section>
    </main>
  );
}
