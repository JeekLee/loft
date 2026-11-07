import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type CSSProperties } from "react";
import { libraryErrorKey, libraryQueryKey } from "@/entities/library";
import type { Upload } from "@/entities/upload";
import { UploadForm } from "@/features/my-uploads";
import { libraryApi } from "@/shared/api/library";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";
import { tokens } from "@/shared/ui/tokens";

/** Keep file creation separate from membership recovery: retries only attach the saved upload. */
export function LibraryUploadDialog({ folderId, onClose, onUploaded }: {
  folderId: string | null; onClose: () => void; onUploaded: (upload: Upload) => void;
}) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const [created, setCreated] = useState<Upload | null>(null);
  const attach = useMutation({
    mutationFn: async (upload: Upload) => {
      if (folderId) await libraryApi.addUpload({ uploadId: upload.id, folderIds: [folderId] });
      return upload;
    },
    // This is a distinct membership write, after upload settlement refreshed the automatic item.
    onSettled: () => client.invalidateQueries({ queryKey: libraryQueryKey }),
    onSuccess: upload => onUploaded(upload),
  });
  return <Modal hideCloseButton={created === null} phoneSheet title={t("upload.open")} onClose={onClose}>
    <div className="bag-upload-form" style={{ "--bag-target": tokens.target.windowControl } as CSSProperties}>
      {created ? <div className="flex flex-col gap-4">
        <p role="status">{t(attach.isPending ? "library.attachingUpload" : "library.uploadCreated", { title: created.title })}</p>
        {attach.isError ? <>
          <p role="alert" className="text-danger">{t(libraryErrorKey(attach.error))}</p>
          <button type="button" className={buttonClass("primary")} onClick={() => attach.mutate(created)}>{t("library.retryUploadAttachment")}</button>
        </> : null}
      </div> : <UploadForm onCancel={onClose} onUploaded={upload => { if (!folderId) { onUploaded(upload); return; } setCreated(upload); attach.mutate(upload); }} />}
    </div>
  </Modal>;
}
