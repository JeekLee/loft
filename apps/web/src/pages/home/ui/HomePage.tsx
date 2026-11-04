import { useTranslation } from "@/shared/lib/i18n";
import { ConnectionIndicator } from "@/widgets/connection-indicator";

export function HomePage() {
  const { t } = useTranslation();

  return (
    <main className="flex h-full flex-col items-center justify-center gap-4 p-6">
      <h1 className="text-3xl font-bold text-accent">{t("app.shortName")}</h1>
      <p className="text-lg text-text-muted">{t("home.subtitle")}</p>
      <div className="fixed bottom-4 right-4">
        <ConnectionIndicator />
      </div>
    </main>
  );
}
