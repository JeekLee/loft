import { useTranslation } from "@/shared/lib/i18n";

export function HomePage() {
  const { t } = useTranslation();

  return (
    <main className="flex h-full flex-col items-center justify-center gap-4 p-6">
      <h1 className="text-3xl font-bold text-accent">{t("home.title")}</h1>
      <p className="text-lg text-text-muted">{t("home.subtitle")}</p>
    </main>
  );
}
