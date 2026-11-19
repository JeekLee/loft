import { GatheringManagement } from "@/features/manage-gathering";
import { gatheringKeys, gatheringManagementApi, useGatheringQuery, deriveGatheringState, systemNow } from "@/entities/gathering";
import { features } from "@/shared/config/features";
import { AnnouncementManagement } from "@/features/studio-announcement-management";
import { StudioPlaylistEditor, StudioPlaylistPreview } from "@/features/studio-playlist";
import { PlaylistAddDialog } from "@/features/queue-add";
import { loadSoundCloudApi } from "@/features/playback-player";
import { StudioKind } from "@loft/protocol";
import { useEffect, useRef, useState } from "react";
import { useStudioInfo, useMyStudio } from "@/entities/studio";
import { useWorldState, type WorldStudio } from "@/entities/world";
import { useComputerWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { DesignManagement, DoorManagement, RegularsManagement, KickManagement, QueueManagement, managementTabGroups, plateVariables, StudioDoorInfo, type ManagementTab } from "@/features/studio-management";
import { StudioOwnerPanel } from "@/features/studio-owner";
import { StudioDelaySetting } from "@/features/playback-delay";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";
import { ComputerCategoryIcon } from "./ComputerCategoryIcon";
import "./computer.css";

const PLAYLIST_MODE = "owner";
const INFO_TAB = "info";
export function StudioComputer() {
  const state = useComputerWindow();
  const tabHistoryRef = useRef<Record<string, string>>({});
  const [active, setActive] = useState<ManagementTab | "gatherings">("basic");
  const studio = useWorldState((s) => s.studio);
  const self = useWorldState((s) => s.selfUserId);
  const { t } = useTranslation();
  const gatherings = useGatheringQuery(gatheringKeys.owner, signal => gatheringManagementApi().list(signal), state.open && studio?.kind === StudioKind.ALLOCATED && studio.ownerUserId === self);
  const live = gatherings.data?.items.some(item => deriveGatheringState(item, systemNow(), gatherings.data?.clockOffset ?? 0) === "LIVE");
  const groups = features.studioEvents ? [...managementTabGroups.filter(group => group.id !== "announcements"), { id: "inform" as const, tabs: ["announcements", "gatherings"] as (ManagementTab | "gatherings")[] }] : managementTabGroups;
  useWorldWindowShortcut("computer");
  useEffect(() => { if (state.open && !studio) state.closeComputer(); }, [state.open, state.closeComputer, studio]);
  if (!state.open || !studio) return null;
  const owner = studio.kind === StudioKind.ALLOCATED && studio.ownerUserId === self;
  return (
    <GameWindow kicker={t("computer.kicker")} footer={<p className="text-xs text-text-muted">{t("computer.footer")}</p>} title={t(owner ? "computer.manageTitle" : "computer.infoTitle")} onClose={state.closeComputer}
      tabHistoryRef={tabHistoryRef}
      tabGroups={owner ? groups.map((group) => ({ ...group, icon: <ComputerCategoryIcon category={group.id} />, label: t(`management.groups.${group.id}`), tabs: group.tabs.map((id) => ({ id, label: t(`management.tabs.${id}`), badge: id === "gatherings" && live ? t("gathering.new") : undefined })) })) : undefined}
      tabs={owner ? undefined : [{ id: INFO_TAB, label: t("computer.infoTab") }]} activeTab={owner ? active : INFO_TAB} onTabChange={(id) => setActive(id as ManagementTab | "gatherings")}>
      <div className="studio-computer" style={plateVariables}>
        {owner ? <Owner key={studio.studioId} studio={studio} active={active} onReturned={state.closeComputer} /> : <Info key={studio.studioId} studio={studio} />}
      </div>
    </GameWindow>
  );
}
function Owner({ studio, active, onReturned }: { studio: WorldStudio; active: ManagementTab | "gatherings"; onReturned: () => void }) {
  const { t } = useTranslation();
  const mine = useMyStudio();
  const [adding, setAdding] = useState(false);
  const design = mine.data?.studio?.design ?? "default";
  const [stale, setStale] = useState<string | null>(null);
  return <>
    {adding ? <PlaylistAddDialog studioId={studio.studioId} mode={PLAYLIST_MODE} onClose={() => setAdding(false)} loadSoundCloudApi={loadSoundCloudApi} /> : null}
    {active === "door" ? <p className="text-sm text-text-muted">{t("management.photo.doorHint")}</p> : null}
    {active === "gatherings" && features.studioEvents ? <GatheringManagement /> : active === "announcements" ? <AnnouncementManagement studioId={studio.studioId} /> : active === "design" ? <DesignManagement studioId={studio.studioId} /> : active === "playlist" ? <StudioPlaylistEditor studioId={studio.studioId} onAdd={() => setAdding(true)} /> : active === "door" ? <DoorManagement studio={studio} /> : active === "regulars" ? <RegularsManagement /> : active === "kick" ? <KickManagement /> : active === "queue" ? <QueueManagement studioId={studio.studioId} /> : <>
    {stale ? <p role="alert" className="text-sm text-danger">{stale}</p> : null}
    {stale && mine.data?.studio === null ? null : <StudioOwnerPanel studio={{ design, id: studio.studioId, name: studio.name, locked: studio.locked, floor: Number(studio.floorId), slot: studio.slot, intro: "", plateColor: null, doorIntro: "", doorPhotoVersion: 0 }} onReturned={onReturned} onStale={setStale}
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
    {info.data && !publicStudio ? <section className="computer-section">
      <h4 className="font-semibold">{t("management.info.door")}</h4>
      <StudioDoorInfo {...info.data} name={studio.name} slot={studio.slot} />
    </section> : null}
    <section className="computer-section">
      {!publicStudio ? <h4 className="font-semibold">{t("management.info.ownerLocation")}</h4> : <p className="text-sm text-text-muted">{t("computer.owner")}</p>}
      {publicStudio ? <p>{t("computer.publicOwner")}</p> : info.data ? <p>{info.data.owner?.name && info.data.owner.tag ? `${info.data.owner.name}#${info.data.owner.tag}` : t("computer.deletedOwner")}</p> : <p role={info.isError ? "alert" : "status"}>{t(info.isError ? "studio.loadFailed" : "studio.loading")}</p>}
      <p className="text-sm text-text-muted">{publicStudio ? t("computer.publicLocation") : t("computer.location", { location: t("computer.locationLabel", { floor: Number(studio.floorId), slot: studio.slot }), state: t(studio.locked ? "studio.owner.locked" : "studio.owner.open") })}</p>
    </section>
    <StudioPlaylistPreview studioId={studio.studioId} />
    <section className="computer-section">
      <h4 className="font-semibold">{t("computer.people", { count: Object.keys(people).length })}</h4>
      <ul>{Object.values(people).map((person) => <li key={person.userId} className="border-b border-border py-3">{person.name}</li>)}</ul>
    </section>
  </>;
}
