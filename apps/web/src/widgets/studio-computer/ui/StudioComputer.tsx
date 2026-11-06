import { StudioKind } from "@loft/protocol";
import { useEffect, useState } from "react";
import { useStudioInfo, useMyStudio } from "@/entities/studio";
import { useWorldState, type WorldStudio } from "@/entities/world";
import { useComputerWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { features } from "@/shared/config/features";
import { DoorManagement, RegularsManagement, KickManagement, QueueManagement, managementTabs, plateVariables, StudioDoorInfo, type ManagementTab } from "@/features/studio-management";
import { StudioOwnerPanel } from "@/features/studio-owner";
import { StudioDelaySetting } from "@/features/playback-delay";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";
import "./computer.css";

export function StudioComputer() {
  const state = useComputerWindow();
  const [active, setActive] = useState<ManagementTab>("basic");
  const studio = useWorldState((s) => s.studio);
  const self = useWorldState((s) => s.selfUserId);
  const { t } = useTranslation();
  useWorldWindowShortcut("computer");
  useEffect(() => { if (state.open && !studio) state.closeComputer(); }, [state.open, state.closeComputer, studio]);
  if (!state.open || !studio) return null;
  const owner = studio.kind === StudioKind.ALLOCATED && studio.ownerUserId === self;
  const tab = owner ? "manage" : "info";
  const managed = owner && features.studioManagement;
  const ownerTab = managed ? active : managementTabs[0];
  return (
    <GameWindow kicker={t("computer.kicker")} footer={<p className="text-xs text-text-muted">{t("computer.footer")}</p>} title={t(owner ? "computer.manageTitle" : "computer.infoTitle")} onClose={state.closeComputer}
      tabs={managed ? managementTabs.map((id) => ({ id, label: t(`management.tabs.${id}`) })) : [{ id: tab, label: t(owner ? "computer.manageTab" : "computer.infoTab") }]} activeTab={managed ? active : tab} onTabChange={(id) => setActive(id as ManagementTab)}>
      <div className="studio-computer" data-management={features.studioManagement || undefined} style={plateVariables}>
        {owner ? <Owner key={studio.studioId} studio={studio} active={ownerTab} onReturned={state.closeComputer} /> : <Info key={studio.studioId} studio={studio} />}
      </div>
    </GameWindow>
  );
}
function Owner({ studio, active, onReturned }: { studio: WorldStudio; active: ManagementTab; onReturned: () => void }) {
  const { t } = useTranslation();
  const mine = useMyStudio();
  const [stale, setStale] = useState<string | null>(null);
  return <>
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h3 className="font-sans font-semibold text-xl text-text">{studio.name}</h3>
      <span className="text-sm text-warm">{t("computer.location", { location: t("computer.locationLabel", { floor: Number(studio.floorId), slot: studio.slot }), state: t(studio.locked ? "studio.owner.locked" : "studio.owner.open") })}</span>
    </div>
    {active === "door" ? <p className="text-sm text-text-muted">{t("management.photo.doorHint")}</p> : null}
    {active === "door" ? <DoorManagement studio={studio} /> : active === "regulars" ? <RegularsManagement /> : active === "kick" ? <KickManagement /> : active === "queue" ? <QueueManagement studioId={studio.studioId} /> : <>
    {stale ? <p role="alert" className="text-sm text-danger">{stale}</p> : null}
    {stale && mine.data?.studio === null ? null : <StudioOwnerPanel studio={{ id: studio.studioId, name: studio.name, locked: studio.locked, floor: Number(studio.floorId), slot: studio.slot, intro: "", plateColor: null, doorIntro: "", doorPhotoVersion: 0 }} onReturned={onReturned} onStale={setStale}
      beforeReturn={<section className="computer-delay"><StudioDelaySetting studioId={studio.studioId} /></section>} />}
    </>}
  </>;
}
function Info({ studio }: { studio: WorldStudio }) {
  const { t } = useTranslation();
  const info = useStudioInfo(studio.studioId);
  const people = useWorldState((s) => s.people);
  const publicStudio = studio.kind === StudioKind.PUBLIC;
  return <>
    <h3 className="font-sans font-semibold text-xl text-text">{studio.name}</h3>
    {features.studioManagement && info.data && !publicStudio ? <section className="computer-section">
      <h4 className="font-semibold">{t("management.info.door")}</h4>
      <StudioDoorInfo {...info.data} name={studio.name} slot={studio.slot} />
    </section> : null}
    <section className="computer-section">
      {features.studioManagement && !publicStudio ? <h4 className="font-semibold">{t("management.info.ownerLocation")}</h4> : <p className="text-sm text-text-muted">{t("computer.owner")}</p>}
      {publicStudio ? <p>{t("computer.publicOwner")}</p> : info.data ? <p>{info.data.owner?.name && info.data.owner.tag ? `${info.data.owner.name}#${info.data.owner.tag}` : t("computer.deletedOwner")}</p> : <p role={info.isError ? "alert" : "status"}>{t(info.isError ? "studio.loadFailed" : "studio.loading")}</p>}
      <p className="text-sm text-text-muted">{publicStudio ? t("computer.publicLocation") : t("computer.location", { location: t("computer.locationLabel", { floor: Number(studio.floorId), slot: studio.slot }), state: t(studio.locked ? "studio.owner.locked" : "studio.owner.open") })}</p>
    </section>
    <section className="computer-section">
      <h4 className="font-semibold">{t("computer.people", { count: Object.keys(people).length })}</h4>
      <ul>{Object.values(people).map((person) => <li key={person.userId} className="border-b border-border py-3">{person.name}</li>)}</ul>
    </section>
  </>;
}
