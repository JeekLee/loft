import { Link } from "react-router";

import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { BubbleInput } from "@/features/bubble-input";
import { ElevatorDialog } from "@/features/elevator";
import { EmoteBar } from "@/features/emote-bar";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";
import { ConnectionIndicator } from "@/widgets/connection-indicator";
import { PeoplePanel } from "@/widgets/people-panel";
import { WorldLayout } from "@/widgets/world-layout";
import { WorldMap } from "@/widgets/world-map";
import { WorldNotice } from "@/widgets/world-notice";

/**
 * The world screen (spec §8 B안): map on the left with the bubble input and emote bar under it, the 사람
 * panel on the right (a drawer below 900px), the viewer's `name#tag` top right linking to settings.
 */
export function HomePage() {
  const { t } = useTranslation();
  const { data: viewer } = useViewer();

  return (
    <>
      <WorldLayout
        header={
          <>
            <Wordmark size="compact" as="h1" />
            <div className="flex min-w-0 items-center gap-3">
              {/* Diagnostic only; on narrow screens the name keeps the room. */}
              <div className="hidden sm:block">
                <ConnectionIndicator />
              </div>
              {isOnboarded(viewer) ? (
                <Link
                  to={routePaths.settings}
                  aria-label={t("home.openSettings", { display: viewer.nickname.display })}
                  className="flex min-h-10 shrink-0 items-center whitespace-nowrap rounded-lg border border-border bg-surface px-3 transition-colors hover:border-primary"
                >
                  <DisplayName nickname={viewer.nickname} />
                </Link>
              ) : null}
            </div>
          </>
        }
        map={<WorldMap />}
        overlay={<WorldNotice />}
        controls={
          <>
            <EmoteBar />
            <BubbleInput />
          </>
        }
        panel={<PeoplePanel />}
      />
      <ElevatorDialog />
    </>
  );
}
