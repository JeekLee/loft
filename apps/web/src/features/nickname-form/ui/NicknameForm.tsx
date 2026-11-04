import { useMutation } from "@tanstack/react-query";
import { type FormEvent, useId, useRef, useState } from "react";

import type { Viewer } from "@/entities/viewer";
import { useTranslation } from "@/shared/lib/i18n";
import {
  checkNickname,
  NICKNAME_MAX_LENGTH,
  NICKNAME_MIN_LENGTH,
  type NicknameCheck,
  nicknameLength,
} from "@/shared/lib/nickname";
import { buttonClass } from "@/shared/ui/button";

import { updateNickname } from "../api/update-nickname";
import { nicknameErrorMessage, nicknameIssueMessage } from "../model/messages";

type NicknameFormProps = {
  /** Current name when renaming. */
  initialName?: string;
  /** Input label; default `nickname.label`. */
  label?: string;
  submitLabel: string;
  /** The `Viewer` the server returned (with the assigned or kept tag). */
  onSaved: (viewer: Viewer) => void;
};

/**
 * Name input with remaining count and live rule messages. The client check mirrors the
 * server's rules for feedback only; the server's answer (IDN-001/002/003) is shown as is.
 */
export function NicknameForm({ initialName = "", label, submitLabel, onSaved }: NicknameFormProps) {
  const { t } = useTranslation();
  const inputId = useId();
  const hintId = useId();
  const messageId = useId();
  const inputRef = useRef<HTMLInputElement>(null);

  const [value, setValue] = useState(initialName);
  const [touched, setTouched] = useState(false);
  // While a Korean IME is composing, the value holds bare jamo (e.g. "루ㄴ"); keep the last
  // message until the syllable is complete instead of flashing "invalid characters".
  const composing = useRef(false);
  const [check, setCheck] = useState<NicknameCheck>(() => checkNickname(initialName));

  const mutation = useMutation({ mutationFn: updateNickname, onSuccess: onSaved });

  const remaining = NICKNAME_MAX_LENGTH - nicknameLength(value);
  const issue = touched && !check.ok ? check.issue : null;
  const serverError = mutation.isError ? nicknameErrorMessage(mutation.error) : null;
  const invalid = issue !== null || serverError !== null;

  const update = (next: string) => {
    setValue(next);
    setTouched(true);
    if (mutation.isError) mutation.reset();
    if (!composing.current) setCheck(checkNickname(next));
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const result = checkNickname(value);
    setTouched(true);
    setCheck(result);
    if (!result.ok) {
      inputRef.current?.focus();
      return;
    }
    mutation.mutate(result.name);
  };

  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-3">
      <div className="flex items-baseline justify-between gap-4">
        <label htmlFor={inputId} className="text-sm font-semibold text-text">
          {label ?? t("nickname.label")}
        </label>
        <span className={`text-xs ${remaining < 0 ? "text-danger" : "text-text-muted"}`}>
          {remaining < 0 ? t("nickname.over", { count: -remaining }) : t("nickname.remaining", { count: remaining })}
        </span>
      </div>
      <input
        ref={inputRef}
        id={inputId}
        name="nickname"
        type="text"
        autoComplete="nickname"
        spellCheck={false}
        value={value}
        onChange={(event) => update(event.target.value)}
        onCompositionStart={() => {
          composing.current = true;
        }}
        onCompositionEnd={(event) => {
          composing.current = false;
          setCheck(checkNickname(event.currentTarget.value));
        }}
        aria-invalid={invalid}
        aria-describedby={`${hintId} ${messageId}`}
        className={`rounded-lg border bg-bg px-4 py-3 text-base text-text transition-colors ${
          invalid ? "border-danger focus-visible:outline-danger" : "border-border focus:border-primary"
        }`}
      />
      <p id={hintId} className="text-xs text-text-muted">
        {t("nickname.hint", { min: NICKNAME_MIN_LENGTH, max: NICKNAME_MAX_LENGTH })}
      </p>
      <div id={messageId} className="min-h-5 text-sm text-danger">
        {serverError !== null ? (
          <p role="alert">{serverError}</p>
        ) : (
          <p aria-live="polite">{issue !== null ? nicknameIssueMessage(issue) : null}</p>
        )}
      </div>
      <button type="submit" disabled={mutation.isPending} className={`${buttonClass("primary")} self-start`}>
        {mutation.isPending ? t("nickname.saving") : submitLabel}
      </button>
    </form>
  );
}
