import { useRef, type ReactNode } from "react";
import { ApiError } from "@/shared/api/http";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

export type ManagementError =
  | "cap"
  | "self"
  | "notFound"
  | "format"
  | "already"
  | "rate"
  | "stale"
  | "generic";
export function errorKey(error: unknown): ManagementError {
  if (error instanceof ApiError) {
    if (error.code === "STU-020") return "cap";
    if (error.code === "STU-021") return "self";
    if (error.code === "STU-022") return "notFound";
    if (error.code === "STU-023") return "format";
    if (error.status === 429) return "rate";
    if (["STU-012", "STU-013"].includes(error.code ?? "")) return "stale";
  }
  return "generic";
}
export function Section({ title, children }: { title?: string; children: ReactNode }) {
  return (
    <section className="management-section">
      {title ? <h4>{title}</h4> : null}
      {children}
    </section>
  );
}
export function Confirm({
  title,
  body,
  busy,
  error,
  onCancel,
  onConfirm,
  action,
}: {
  title: string;
  body: ReactNode;
  busy: boolean;
  error?: string;
  onCancel: () => void;
  onConfirm: () => void;
  action: string;
}) {
  const { t } = useTranslation();
  const cancel = useRef<HTMLButtonElement>(null);
  return (
    <Modal
      title={title}
      hideCloseButton
      onClose={() => {
        if (!busy) onCancel();
      }}
      initialFocusRef={cancel}
    >
      <div className="management-stack">{body}</div>
      {error && (
        <p role="alert" className="text-danger">
          {error}
        </p>
      )}
      <div className="management-row justify-end">
        <button
          ref={cancel}
          type="button"
          className={buttonClass("secondary")}
          onClick={onCancel}
          disabled={busy}
        >
          {t("computer.cancel")}
        </button>
        <button type="button" className={buttonClass("dangerSolid")} disabled={busy} onClick={onConfirm}>
          {busy ? t("management.saving") : action}
        </button>
      </div>
    </Modal>
  );
}
export function LoadState({ error }: { error: boolean }) {
  const { t } = useTranslation();
  return <p role={error ? "alert" : "status"}>{t(error ? "studio.loadFailed" : "studio.loading")}</p>;
}
export function SaveState({
  pending,
  error,
  success,
}: {
  pending: boolean;
  error: unknown;
  success: boolean;
}) {
  const { t } = useTranslation();
  return error ? (
    <p className="text-danger" role="alert">
      {t(`management.error.${errorKey(error)}`)}
    </p>
  ) : pending || success ? (
    <p role="status">{t(pending ? "management.saving" : "management.saved")}</p>
  ) : null;
}
