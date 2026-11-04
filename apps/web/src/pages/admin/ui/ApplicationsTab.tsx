import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { isStaleStudioError, studioErrorMessage, studioLocation } from "@/entities/studio";
import { type AdminStudioApplication, adminStudioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

import { applicationsQuery, refreshAdminLists } from "../api/admin.queries";
import { Flash, useFlash } from "./Flash";
import { ListState } from "./ListState";
import { ReasonDialog } from "./ReasonDialog";
import { userDisplay } from "./user-display";

/** Pending applications, oldest first: approve (lowest free slot) or reject with a reason. */
export function ApplicationsTab() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const query = useQuery(applicationsQuery());
  const [flash, setFlash] = useFlash();
  const [rejecting, setRejecting] = useState<AdminStudioApplication | null>(null);

  const failed = (error: unknown) => {
    setFlash({ tone: "error", text: studioErrorMessage(error) });
    if (isStaleStudioError(error)) refreshAdminLists(queryClient);
  };

  const approve = useMutation({
    mutationFn: (application: AdminStudioApplication) => adminStudioApi.approve(application.id),
    onMutate: () => setFlash(null),
    onSuccess: (result, application) => {
      setFlash({
        tone: "done",
        text: t("admin.applications.approved", {
          name: application.name,
          location: studioLocation(result.floor, result.slot),
        }),
      });
      refreshAdminLists(queryClient);
    },
    onError: failed,
  });

  const reject = useMutation({
    mutationFn: ({ application, reason }: { application: AdminStudioApplication; reason: string }) =>
      adminStudioApi.reject(application.id, reason),
    onSuccess: (_, { application }) => {
      setRejecting(null);
      setFlash({ tone: "done", text: t("admin.applications.rejected", { name: application.name }) });
      refreshAdminLists(queryClient);
    },
    onError: (error) => {
      // A stale application closes the dialog and says so in the tab; other errors stay in the dialog.
      if (isStaleStudioError(error)) {
        setRejecting(null);
        failed(error);
      }
    },
  });

  return (
    <div className="flex flex-col gap-3">
      <Flash message={flash} />
      <ListState data={query.data} isError={query.isError} empty={t("admin.applications.empty")}>
        {(applications) => (
          <ul className="flex flex-col gap-3">
            {applications.map((application) => (
              <li key={application.id} className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-4">
                <p className="break-words font-semibold text-text">{application.name}</p>
                <p className="break-words text-sm text-text-muted">
                  {application.intro === "" ? t("admin.applications.noIntro") : application.intro}
                </p>
                <p className="text-xs text-text-muted">
                  <span>
                    {t("admin.applications.applicant", {
                      display: userDisplay(application.applicant, t("admin.deletedUser")),
                    })}
                  </span>
                  <span className="mx-2" aria-hidden="true">
                    ·
                  </span>
                  <span>{t("admin.applications.submittedAt", { time: formatStudioTime(application.submittedAt) })}</span>
                </p>
                <div className="flex flex-wrap justify-end gap-2">
                  <button
                    type="button"
                    aria-label={t("admin.applications.rejectLabel", { name: application.name })}
                    disabled={approve.isPending}
                    onClick={() => {
                      reject.reset();
                      setRejecting(application);
                    }}
                    className={`${buttonClass("danger")} min-h-10`}
                  >
                    {t("admin.applications.reject")}
                  </button>
                  <button
                    type="button"
                    aria-label={t("admin.applications.approveLabel", { name: application.name })}
                    disabled={approve.isPending}
                    onClick={() => approve.mutate(application)}
                    className={`${buttonClass("primary")} min-h-10`}
                  >
                    {t("admin.applications.approve")}
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </ListState>
      {rejecting !== null ? (
        <ReasonDialog
          title={t("admin.applications.rejectTitle", { name: rejecting.name })}
          submitLabel={t("admin.reason.submitReject")}
          pending={reject.isPending}
          error={reject.error}
          onSubmit={(reason) => reject.mutate({ application: rejecting, reason })}
          onClose={() => setRejecting(null)}
        />
      ) : null}
    </div>
  );
}
