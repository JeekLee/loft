import { type FormEvent, useId, useState } from "react";

import { LengthCounter, studioErrorMessage, studioIssueMessages } from "@/entities/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { checkReason, STUDIO_REASON_MAX_LENGTH } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

type ReasonDialogProps = {
  title: string;
  lead?: string;
  submitLabel: string;
  pending: boolean;
  /** The failed request, shown by code. */
  error: unknown;
  onSubmit: (reason: string) => void;
  onClose: () => void;
};

/** A reason (trimmed, 1–200 code points, STU-014) for rejecting an application or revoking a studio. */
export function ReasonDialog({ title, lead, submitLabel, pending, error, onSubmit, onClose }: ReasonDialogProps) {
  const { t } = useTranslation();
  const inputId = useId();
  const hintId = useId();
  const messageId = useId();
  const [value, setValue] = useState("");
  const [touched, setTouched] = useState(false);
  const check = checkReason(value);
  const issue = touched && !check.ok ? check.issue : null;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (check.ok) onSubmit(check.value);
  };

  return (
    <Modal title={title} onClose={() => (pending ? undefined : onClose())}>
      <form noValidate onSubmit={submit} className="flex flex-col gap-2">
        {lead ? <p className="text-sm text-text-muted">{lead}</p> : null}
        <div className="flex items-baseline justify-between gap-4">
          <label htmlFor={inputId} className="text-sm font-semibold text-text">
            {t("admin.reason.label")}
          </label>
          <LengthCounter value={value.trim()} max={STUDIO_REASON_MAX_LENGTH} />
        </div>
        <textarea
          id={inputId}
          rows={3}
          value={value}
          onChange={(event) => {
            setValue(event.target.value);
            setTouched(true);
          }}
          aria-invalid={issue !== null}
          aria-describedby={`${hintId} ${messageId}`}
          className={`resize-y rounded-lg border bg-bg px-4 py-3 text-base text-text ${
            issue !== null ? "border-danger focus-visible:outline-danger" : "border-border focus:border-primary"
          }`}
        />
        <p id={hintId} className="text-xs text-text-muted">
          {t("admin.reason.hint", { max: STUDIO_REASON_MAX_LENGTH })}
        </p>
        <div id={messageId} className="min-h-5 text-sm text-danger">
          {error ? (
            <p role="alert">{studioErrorMessage(error)}</p>
          ) : (
            <p aria-live="polite">{issue !== null ? studioIssueMessages.reason(issue) : null}</p>
          )}
        </div>
        <button type="submit" disabled={pending} className={`${buttonClass("dangerSolid")} min-h-10 self-end`}>
          {pending ? t("admin.reason.pending") : submitLabel}
        </button>
      </form>
    </Modal>
  );
}
