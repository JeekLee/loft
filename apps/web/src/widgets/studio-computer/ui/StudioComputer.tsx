import { StudioKind } from "@loft/protocol";
import { useEffect, useState } from "react";
import { useStudioInfo, useMyStudio } from "@/entities/studio";
import { useWorldState, type WorldStudio } from "@/entities/world";
import { useComputerWindow, useWorldWindowShortcut } from "@/features/game-shell";
import { StudioOwnerPanel } from "@/features/studio-owner";
import { StudioDelaySetting } from "@/features/playback-delay";
import { useTranslation } from "@/shared/lib/i18n";
import { GameWindow } from "@/shared/ui/window";
import "./computer.css";

export function StudioComputer() {
  const state = useComputerWindow();
  const studio = useWorldState((s) => s.studio);
  const self = useWorldState((s) => s.selfUserId);
  const { t } = useTranslation();
  useWorldWindowShortcut("computer");
  useEffect(() => { if (state.open && !studio) state.closeComputer(); }, [state.open, state.closeComputer, studio]);
  if (!state.open || !studio) return null;
  const owner = studio.kind === StudioKind.ALLOCATED && studio.ownerUserId === self;
  const tab = owner ? "manage" : "info";
  return (
    <GameWindow kicker={t("computer.kicker")} footer={<p className="text-xs text-text-muted">{t("computer.footer")}</p>} title={t(owner ? "computer.manageTitle" : "computer.infoTitle")} onClose={state.closeComputer}
      tabs={[{ id: tab, label: t(owner ? "computer.manageTab" : "computer.infoTab") }]} activeTab={tab}>
      <div className="studio-computer">
        {owner ? <Owner key={studio.studioId} studio={studio} onReturned={state.closeComputer} /> : <Info key={studio.studioId} studio={studio} />}
      </div>
    </GameWindow>
  );
}
function Owner({ studio, onReturned }: { studio: WorldStudio; onReturned: () => void }) {
  const { t } = useTranslation();
  const mine = useMyStudio();
  const [stale, setStale] = useState<string | null>(null);
  return <>
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h3 className="font-pixel text-xl text-text">{studio.name}</h3>
      <span className="text-sm text-warm">{t("computer.location", { location: t("computer.locationLabel", { floor: Number(studio.floorId), slot: studio.slot }), state: t(studio.locked ? "studio.owner.locked" : "studio.owner.open") })}</span>
    </div>
    {stale ? <p role="alert" className="text-sm text-danger">{stale}</p> : null}
    {stale && mine.data?.studio === null ? null : <StudioOwnerPanel computerLayout studio={{ id: studio.studioId, name: studio.name, locked: studio.locked, floor: Number(studio.floorId), slot: studio.slot, intro: "" }} onReturned={onReturned} onStale={setStale}
      beforeReturn={<section className="computer-delay"><StudioDelaySetting fixedDecimals studioId={studio.studioId} label={t("computer.delayLabel")} hint={t("computer.delayHint")} /></section>} />}
  </>;
}
function Info({ studio }: { studio: WorldStudio }) {
  const { t } = useTranslation();
  const info = useStudioInfo(studio.studioId);
  const people = useWorldState((s) => s.people);
  const publicStudio = studio.kind === StudioKind.PUBLIC;
  return <>
    <h3 className="font-pixel text-xl text-text">{studio.name}</h3>
    <section className="computer-section">
      <p className="text-sm text-text-muted">{t("computer.owner")}</p>
      {publicStudio ? <p>{t("computer.publicOwner")}</p> : info.data ? <p>{info.data.owner?.name && info.data.owner.tag ? `${info.data.owner.name}#${info.data.owner.tag}` : t("computer.deletedOwner")}</p> : <p role={info.isError ? "alert" : "status"}>{t(info.isError ? "studio.loadFailed" : "studio.loading")}</p>}
      <p className="text-sm text-text-muted">{publicStudio ? t("computer.publicLocation") : t("computer.location", { location: t("computer.locationLabel", { floor: Number(studio.floorId), slot: studio.slot }), state: t(studio.locked ? "studio.owner.locked" : "studio.owner.open") })}</p>
    </section>
    <section className="computer-section">
      <h4 className="font-semibold">{t("computer.people", { count: Object.keys(people).length })}</h4>
      <ul>{Object.values(people).map((person) => <li key={person.userId} className="border-b border-border py-3">{person.name}</li>)}</ul>
    </section>
  </>;
}
