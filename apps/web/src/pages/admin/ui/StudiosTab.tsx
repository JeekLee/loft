import { gatheringApi, gatheringKeys } from "@/entities/gathering";
import { GatheringManagement } from "@/features/manage-gathering";
import { features } from "@/shared/config/features";
import { AnnouncementManagement } from "@/features/studio-announcement-management";
import { Modal } from "@/shared/ui/modal";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { isStaleStudioError, studioErrorMessage, studioLocation } from "@/entities/studio";
import { type AdminStudio, adminStudioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { DoorPhoto } from "@/shared/ui/door-photo";

import { buttonClass } from "@/shared/ui/button";

import { refreshAdminLists, studiosQuery } from "../api/admin.queries";
import { Flash, useFlash } from "./Flash";
import { ListState } from "./ListState";
import { DoorPhotoRemoval } from "./DoorPhotoRemoval";
import { ReasonDialog } from "./ReasonDialog";
import { userDisplay } from "./user-display";

/** Allocated studios (public ones have their own tab): revoke with a reason. */
const ANNOUNCEMENT_MODE = "moderation";
export function StudiosTab() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const query = useQuery(studiosQuery());
  const [flash, setFlash] = useFlash();
  const [revoking, setRevoking] = useState<AdminStudio | null>(null);
  const counts = useQuery({ queryKey: gatheringKeys.counts, queryFn: ({ signal }) => gatheringApi.counts(signal), enabled: features.studioEvents });
  const [gatherings, setGatherings] = useState<AdminStudio | null>(null);
  const [announcements, setAnnouncements] = useState<AdminStudio | null>(null);
  const allocated = query.data?.filter((studio) => studio.kind === "ALLOCATED");

  const revoke = useMutation({
    mutationFn: ({ studio, reason }: { studio: AdminStudio; reason: string }) => adminStudioApi.revoke(studio.id, reason),
    onSuccess: (_, { studio }) => {
      setRevoking(null);
      setFlash({ tone: "done", text: t("admin.studios.revoked", { name: studio.name }) });
      refreshAdminLists(queryClient);
    },
    onError: (error) => {
      if (!isStaleStudioError(error)) return;
      setRevoking(null);
      setFlash({ tone: "error", text: studioErrorMessage(error) });
      refreshAdminLists(queryClient);
    },
  });

  return (
    <div className="flex flex-col gap-3">
      <Flash message={flash} />
      <ListState data={allocated} isError={query.isError} empty={t("admin.studios.empty")}>
        {(studios) => (
          <ul className="flex flex-col gap-3">
            {studios.map((studio) => (
              <li key={studio.id} className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-4">
                <div className="flex items-center gap-3">
                {studio.doorPhotoVersion > 0 ? <DoorPhoto studioId={studio.id} version={studio.doorPhotoVersion} alt={t("admin.doorPhoto.current")} /> : null}
                <div className="flex min-w-0 flex-1 flex-col gap-2">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="min-w-0 break-words font-semibold text-text">{studio.name}</p>
                  {studio.doorPhotoVersion > 0 ? <span className="rounded-lg border border-border px-2 text-xs text-text-muted">{t("admin.doorPhoto.kind")}</span> : null}
                  <span className="rounded-lg border border-border px-2 text-xs text-text-muted">
                    {studioLocation(studio.floor, studio.slot)}
                  </span>
                  {studio.locked ? (
                    <span className="rounded-lg border border-warm px-2 text-xs text-warm">{t("studio.owner.locked")}</span>
                  ) : null}
                </div>
                <p className="text-xs text-text-muted">
                  {studio.owner !== null ? (
                    <span>{t("admin.studios.owner", { display: userDisplay(studio.owner, t("admin.deletedUser")) })}</span>
                  ) : null}
                  {studio.allocatedAt !== null ? (
                    <>
                      <span className="mx-2" aria-hidden="true">
                        ·
                      </span>
                      <span>{t("admin.studios.allocatedAt", { time: formatStudioTime(studio.allocatedAt) })}</span>
                    </>
                  ) : null}
                  {studio.doorPhotoVersion === 0 ? <span className="ml-2">{t("admin.doorPhoto.empty")}</span> : null}
                </p>
                </div>
                </div>
                <div className="flex flex-wrap justify-end gap-2">
                  {features.studioEvents && (counts.data?.[studio.id] ?? 0) > 0 ? <button type="button" className="min-h-11 px-3 text-sm text-primary underline" onClick={() => setGatherings(studio)}>{t("gathering.link", { count: counts.data?.[studio.id] })}</button> : null}
                  {studio.announcementCount > 0 ? <button type="button" className="min-h-11 px-3 text-sm text-primary underline" onClick={() => setAnnouncements(studio)}>{t("studioAnnouncement.link", { count: studio.announcementCount })}</button> : null}
                  <DoorPhotoRemoval studioId={studio.id} name={studio.name} version={studio.doorPhotoVersion} short />
                  <button
                    type="button"
                    aria-label={t("admin.studios.revokeLabel", { name: studio.name })}
                    onClick={() => {
                      revoke.reset();
                      setRevoking(studio);
                    }}
                    className={`${buttonClass("danger")} min-h-10`}
                  >
                    {t("admin.studios.revoke")}
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </ListState>
      {gatherings && features.studioEvents ? <Modal closeInHeader title={t("gathering.moderationTitle", { name: gatherings.name })} onClose={() => setGatherings(null)}><GatheringManagement studioId={gatherings.id} /></Modal> : null}
      {announcements ? <Modal closeInHeader title={t("studioAnnouncement.moderationTitle", { name: announcements.name })} onClose={() => setAnnouncements(null)}><AnnouncementManagement studioId={announcements.id} mode={ANNOUNCEMENT_MODE} /></Modal> : null}
      {revoking !== null ? (
        <ReasonDialog
          title={t("admin.studios.revokeTitle", { name: revoking.name })}
          lead={t("admin.studios.revokeLead")}
          submitLabel={t("admin.reason.submitRevoke")}
          pending={revoke.isPending}
          error={revoke.error}
          onSubmit={(reason) => revoke.mutate({ studio: revoking, reason })}
          onClose={() => setRevoking(null)}
        />
      ) : null}
    </div>
  );
}
