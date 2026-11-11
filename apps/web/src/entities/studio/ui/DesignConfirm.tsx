import { useRef } from "react";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";
import type { StudioDesignId } from "../model/designs";

export function DesignConfirm({ design, count, performing = false, busy, error, onCancel, onConfirm }: {
  design: StudioDesignId; count?: number; performing?: boolean; busy: boolean; error?: string;
  onCancel: () => void; onConfirm: () => void;
}) {
  const { t } = useTranslation();
  const cancel = useRef<HTMLButtonElement>(null);
  return <Modal title={t(`studio.design.confirm.${design}`)} phoneSheet hideCloseButton initialFocusRef={cancel} onClose={() => { if (!busy) onCancel(); }}>
    <p className="text-sm text-text-muted">{count === undefined ? t("studio.design.everyone") : t("studio.design.occupants", { count })}</p>
    {performing ? <p className="text-sm text-text-muted">{t("studio.design.performing")}</p> : null}
    {error ? <p role="alert" className="text-sm text-danger">{error}</p> : null}
    <div className="flex justify-end gap-2">
      <button ref={cancel} type="button" className={buttonClass("secondary")} disabled={busy} onClick={onCancel}>{t("computer.cancel")}</button>
      <button type="button" className={buttonClass("primary")} disabled={busy} onClick={onConfirm}>{t("studio.design.apply")}</button>
    </div>
  </Modal>;
}
