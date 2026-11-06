import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";

import { adminStudioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { DoorPhoto } from "@/shared/ui/door-photo";
import { Modal } from "@/shared/ui/modal";

import { adminQueryKeys } from "../api/admin.queries";

type Props = { studioId: string; name: string; version: number; changed?: boolean; short?: boolean };

/** Removes the current photo after confirmation; both admin tabs refetch the current version. */
export function DoorPhotoRemoval({ studioId, name, version, changed = false, short = false }: Props) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const [confirm, setConfirm] = useState(false);
  const [removed, setRemoved] = useState(false);
  const remove = useMutation({
    mutationFn: () => adminStudioApi.removeDoorPhoto(studioId),
    onSuccess: async () => {
      setConfirm(false);
      setRemoved(true);
      await Promise.all([
        client.invalidateQueries({ queryKey: adminQueryKeys.studios }),
        client.invalidateQueries({ queryKey: adminQueryKeys.reports }),
      ]);
    },
  });
  const close = () => setConfirm(false);

  return (
    <>
      {removed ? <p role="status" className="text-sm text-text-muted">{t("admin.doorPhoto.removed")}</p> : null}
      {version > 0 ? (
        <button
          type="button"
          disabled={remove.isPending}
          onClick={() => { remove.reset(); setConfirm(true); }}
          className={`${buttonClass("danger")} min-h-10`}
        >
          {t(short ? "admin.doorPhoto.removeShort" : "admin.doorPhoto.remove")}
        </button>
      ) : null}
      {confirm ? (
        <Modal title={t("admin.doorPhoto.confirmTitle")} onClose={close} hideCloseButton>
          <div className="flex items-center gap-3">
            <DoorPhoto studioId={studioId} version={version} alt={t("admin.doorPhoto.current")} large />
            <p className="min-w-0 break-words font-semibold text-text">{name}</p>
          </div>
          <p className="text-sm text-text">{t("admin.doorPhoto.confirmLead", { name })}</p>
          {changed ? <p className="text-sm text-warm">{t("admin.doorPhoto.confirmChanged")}</p> : null}
          {remove.isError ? <p role="alert" className="text-sm text-danger">{t("admin.doorPhoto.failed")}</p> : null}
          <div className="flex justify-end gap-3">
            <button type="button" disabled={remove.isPending} onClick={close} className={`${buttonClass("secondary")} min-h-10`}>
              {t("common.cancel")}
            </button>
            <button type="button" disabled={remove.isPending} onClick={() => remove.mutate()} className={`${buttonClass("dangerSolid")} min-h-10`}>
              {t("admin.doorPhoto.confirm")}
            </button>
          </div>
        </Modal>
      ) : null}
    </>
  );
}
