import { Link } from "react-router";

import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { ConnectionIndicator } from "@/widgets/connection-indicator";

/** M0 home (M2 replaces the layout) plus the viewer's name in the top right, linking to settings. */
export function HomePage() {
  const { t } = useTranslation();
  const { data: viewer } = useViewer();

  return (
    <main className="flex h-full flex-col items-center justify-center gap-4 p-6">
      {isOnboarded(viewer) ? (
        <Link
          to={routePaths.settings}
          aria-label={t("home.openSettings", { display: viewer.nickname.display })}
          className="fixed right-4 top-4 rounded-lg border border-border bg-surface px-3 py-1.5 transition-colors hover:border-primary"
        >
          <DisplayName nickname={viewer.nickname} />
        </Link>
      ) : null}
      <h1 className="font-pixel text-3xl text-primary">{t("app.shortName")}</h1>
      <p className="text-lg text-text-muted">{t("app.tagline")}</p>
      <div className="fixed bottom-4 right-4">
        <ConnectionIndicator />
      </div>
    </main>
  );
}
