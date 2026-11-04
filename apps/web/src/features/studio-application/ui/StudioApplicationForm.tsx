import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useId, useRef, useState } from "react";

import {
  isStaleStudioError,
  LengthCounter,
  refetchMyStudio,
  studioErrorMessage,
  studioIssueMessages,
} from "@/entities/studio";
import { studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import {
  checkIntro,
  checkStudioName,
  STUDIO_INTRO_MAX_LENGTH,
  STUDIO_NAME_MAX_LENGTH,
  type StudioTextCheck,
} from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

const fieldClass = (invalid: boolean) =>
  `rounded-lg border bg-bg px-4 py-3 text-base text-text transition-colors ${
    invalid ? "border-danger focus-visible:outline-danger" : "border-border focus:border-primary"
  }`;

/**
 * "작업실 신청": name (1–20 code points, one line) and an optional intro (0–200). The client check mirrors
 * the server for feedback; the server's STU-008/009/010 is shown as is. On success the viewer's studio
 * state is refetched (it now has a pending application, so the caller shows "검토 중").
 *
 * A stale-state error (STU-008: a studio arrived meanwhile) refetches, which may replace this form: its message goes
 * to `onStale`, which the caller shows outside the form (final review M16), and `onStale(null)` on a new attempt.
 */
export function StudioApplicationForm({ onStale }: { onStale: (message: string | null) => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const nameId = useId();
  const nameHintId = useId();
  const nameMessageId = useId();
  const introId = useId();
  const introHintId = useId();
  const introMessageId = useId();
  const nameRef = useRef<HTMLInputElement>(null);
  const introRef = useRef<HTMLTextAreaElement>(null);

  const [name, setName] = useState("");
  const [intro, setIntro] = useState("");
  const [touched, setTouched] = useState({ name: false, intro: false });

  const mutation = useMutation({
    mutationFn: studioApi.apply,
    onSuccess: () => refetchMyStudio(queryClient),
    onError: (error) => {
      if (!isStaleStudioError(error)) return;
      onStale(studioErrorMessage(error));
      void refetchMyStudio(queryClient);
    },
  });

  const nameCheck = checkStudioName(name);
  const introCheck = checkIntro(intro);
  const issue = (check: StudioTextCheck, shown: boolean) => (shown && !check.ok ? check.issue : null);
  const nameIssue = issue(nameCheck, touched.name);
  const introIssue = issue(introCheck, touched.intro);

  const edit = (field: "name" | "intro", value: string) => {
    if (field === "name") setName(value);
    else setIntro(value);
    setTouched((prev) => ({ ...prev, [field]: true }));
    if (mutation.isError) mutation.reset();
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTouched({ name: true, intro: true });
    if (!nameCheck.ok) {
      nameRef.current?.focus();
      return;
    }
    if (!introCheck.ok) {
      introRef.current?.focus();
      return;
    }
    onStale(null);
    mutation.mutate({ name: nameCheck.value, intro: introCheck.value });
  };

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-3">
      <p className="text-sm text-text-muted">{t("studio.apply.lead")}</p>
      <div className="flex items-baseline justify-between gap-4">
        <label htmlFor={nameId} className="text-sm font-semibold text-text">
          {t("studio.apply.name")}
        </label>
        <LengthCounter value={name.trim()} max={STUDIO_NAME_MAX_LENGTH} />
      </div>
      <input
        ref={nameRef}
        id={nameId}
        type="text"
        autoComplete="off"
        value={name}
        onChange={(event) => edit("name", event.target.value)}
        aria-invalid={nameIssue !== null}
        aria-describedby={`${nameHintId} ${nameMessageId}`}
        className={fieldClass(nameIssue !== null)}
      />
      <p id={nameHintId} className="text-xs text-text-muted">
        {t("studio.apply.nameHint", { max: STUDIO_NAME_MAX_LENGTH })}
      </p>
      <p id={nameMessageId} aria-live="polite" className="min-h-5 text-sm text-danger">
        {nameIssue !== null ? studioIssueMessages.name(nameIssue) : null}
      </p>

      <div className="flex items-baseline justify-between gap-4">
        <label htmlFor={introId} className="text-sm font-semibold text-text">
          {t("studio.apply.intro")}
        </label>
        <LengthCounter value={intro} max={STUDIO_INTRO_MAX_LENGTH} />
      </div>
      <textarea
        ref={introRef}
        id={introId}
        rows={3}
        value={intro}
        onChange={(event) => edit("intro", event.target.value)}
        aria-invalid={introIssue !== null}
        aria-describedby={`${introHintId} ${introMessageId}`}
        className={`resize-y ${fieldClass(introIssue !== null)}`}
      />
      <p id={introHintId} className="text-xs text-text-muted">
        {t("studio.apply.introHint", { max: STUDIO_INTRO_MAX_LENGTH })}
      </p>
      <div id={introMessageId} className="min-h-5 text-sm text-danger">
        {mutation.isError && !isStaleStudioError(mutation.error) ? (
          <p role="alert">{studioErrorMessage(mutation.error)}</p>
        ) : (
          <p aria-live="polite">{introIssue !== null ? studioIssueMessages.intro() : null}</p>
        )}
      </div>
      <button type="submit" disabled={mutation.isPending} className={`${buttonClass("primary")} min-h-10 self-start`}>
        {mutation.isPending ? t("studio.apply.pending") : t("studio.apply.submit")}
      </button>
    </form>
  );
}
