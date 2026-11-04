import { Link } from "react-router";

import { DisplayName, isOnboarded, useViewer } from "@/entities/viewer";
import { useWorld, useWorldState } from "@/entities/world";
import { BubbleInput } from "@/features/bubble-input";
import { ElevatorDialog } from "@/features/elevator";
import { EmoteBar } from "@/features/emote-bar";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";
import { ConnectionIndicator } from "@/widgets/connection-indicator";
import { PeoplePanel } from "@/widgets/people-panel";
import { WorldLayout } from "@/widgets/world-layout";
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
        map={<MapSlot />}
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

/**
 * Placeholder for the Phaser map (W7 `widgets/world-map` fills this region and calls
 * `world.openElevator()` at the elevator). Until then it shows the floor and an elevator button so the
 * flow can be used without the map.
 */
function MapSlot() {
  const { t } = useTranslation();
  const world = useWorld();
  const floor = useWorldState((s) => s.floor);
  const joined = useWorldState((s) => s.status === "joined");

  return (
    <section
      aria-label={t("world.map.region")}
      data-world-map-slot
      className="hero-glow flex h-full flex-col items-center justify-center gap-4 bg-bg p-6 pb-32"
    >
      {floor ? <p className="font-pixel text-2xl text-text">{t("world.floor", { number: floor.number })}</p> : null}
      <p className="text-sm text-text-muted">{t("world.map.loading")}</p>
      <button
        type="button"
        disabled={!joined}
        onClick={() => world.openElevator()}
        className="min-h-10 rounded-lg border border-border bg-surface-raised px-4 text-sm text-text hover:border-primary disabled:opacity-60"
      >
        {t("world.map.openElevator")}
      </button>
    </section>
  );
}
