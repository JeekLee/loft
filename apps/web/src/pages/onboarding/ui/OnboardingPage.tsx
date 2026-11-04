import { useTranslation } from "@/shared/lib/i18n";

/** Placeholder until U7 builds the real screen. */
export function OnboardingPage() {
  const { t } = useTranslation();

  return (
    <main className="flex h-full flex-col items-center justify-center gap-4 p-6">
      <h1 className="text-2xl font-bold text-text-primary">{t("onboarding.title")}</h1>
    </main>
  );
}
