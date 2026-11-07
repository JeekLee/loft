import { useMutation, useQueryClient } from "@tanstack/react-query";

import { myUploadsQueryKey, type Upload } from "@/entities/upload";
import { uploadsApi } from "@/shared/api/uploads";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

import { uploadErrorKey } from "../model/upload-rules";

/** "지울까요?": deleting takes the file and every queue item that uses it (plan P9). */
export function DeleteUploadDialog({ upload, onClose, onDeleted, inline = false }: { upload: Upload; onClose: () => void; onDeleted: () => void; inline?: boolean }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const remove = useMutation({
    mutationFn: () => uploadsApi.remove(upload.id),
    onSuccess: () => onDeleted(),
    onSettled: () => void queryClient.invalidateQueries({ queryKey: myUploadsQueryKey }),
  });
  const content = (
      <div className="flex flex-col gap-4">
        <p className="text-sm text-text-muted">{t("upload.delete.body")}</p>
        {remove.isError ? (
          <p role="alert" className="text-sm text-danger">
            {t(uploadErrorKey(remove.error))}
          </p>
        ) : null}
        <div className="flex flex-wrap justify-end gap-2">
          <button type="button" disabled={remove.isPending} onClick={onClose} className={`${buttonClass("secondary")} min-h-10`}>
            {t("upload.delete.cancel")}
          </button>
          <button
            type="button"
            disabled={remove.isPending}
            onClick={() => remove.mutate()}
            className={`${buttonClass("dangerSolid")} min-h-10`}
          >
            {remove.isPending ? t("upload.delete.pending") : t("upload.delete.confirm")}
          </button>
        </div>
      </div>
  );
  if (inline) return content;
  return (
    <Modal
      hideCloseButton
      title={t("upload.delete.title", { title: upload.title })}
      onClose={() => {
        if (!remove.isPending) onClose();
      }}
    >
      {content}
    </Modal>
  );
}
