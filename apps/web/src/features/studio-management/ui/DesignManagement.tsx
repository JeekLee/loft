import { useRef, useState } from "react";
import { useIsMutating, useMutation, useQueryClient } from "@tanstack/react-query";
import { DesignConfirm, designErrorMessage, designThumbnail, refetchMyStudio, studioDesigns, useMyStudio, type StudioDesignId } from "@/entities/studio";
import { useWorld, useWorldState } from "@/entities/world";
import { usePerformState } from "@/entities/perform";
import { studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { LoadState } from "./feedback";
import "./design.css";

export function DesignManagement({ studioId }: { studioId: string }) {
  const { t } = useTranslation();
  const world = useWorld();
  const client = useQueryClient();
  const mine = useMyStudio();
  const people = useWorldState((s) => s.people);
  const self = useWorldState((s) => s.selfUserId);
  const performing = usePerformState((s) => s.studioId === studioId && Boolean(s.active));
  const [confirm, setConfirm] = useState<StudioDesignId | null>(null);
  const inFlight = useRef(false);
  const mutationKey = ["studio-design", studioId];
  const busy = useIsMutating({ mutationKey }) > 0;
  const change = useMutation({
    mutationKey,
    mutationFn: (design: StudioDesignId) => {
      world.expectOwnRedesign(studioId);
      return studioApi.setDesign(design);
    },
    onSuccess: async () => { await refetchMyStudio(client); setConfirm(null); },
    onSettled: () => { inFlight.current = false; },
  });
  const apply = (design: StudioDesignId) => {
    if (inFlight.current || client.isMutating({ mutationKey })) return;
    inFlight.current = true;
    change.mutate(design);
  };
  if (!mine.data?.studio) return <LoadState error={mine.isError} />;
  return <div className="flex min-w-0 flex-col gap-3">
    <p className="text-sm text-text-muted">{t("studio.design.hint")}</p>
    <div className="studio-design-grid">
      {studioDesigns.map((design) => {
        const current = design.id === mine.data.studio?.design;
        return <button key={design.id} type="button" className="studio-design-card" aria-pressed={current} disabled={current || busy} onClick={() => {
          if (inFlight.current || client.isMutating({ mutationKey })) return;
          change.reset();
          if (Object.keys(people).some((id) => id !== self)) setConfirm(design.id);
          else apply(design.id);
        }}>
          <img src={designThumbnail(design.id)} alt="" />
          <span className="studio-design-copy"><strong>{t(`studio.design.name.${design.id}`)}</strong><span className="text-sm text-text-muted">{t("studio.design.summary", { mood: t(design.moodKey), count: design.seats })}</span>{current ? <span className="studio-design-current">{t("studio.design.current")}</span> : null}</span>
        </button>;
      })}
    </div>
    {change.error && !confirm ? <p role="alert" className="text-sm text-danger">{designErrorMessage(change.error)}</p> : null}
    {confirm ? <DesignConfirm design={confirm} count={Object.keys(people).length} performing={performing} busy={busy} error={change.error ? designErrorMessage(change.error) : undefined} onCancel={() => { setConfirm(null); change.reset(); }} onConfirm={() => apply(confirm)} /> : null}
  </div>;
}
