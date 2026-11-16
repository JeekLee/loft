import { type RefObject, useId } from "react";
import { useTranslation } from "@/shared/lib/i18n";
import "./message-textarea.css";
import { isSendKey, MAX_MESSAGE_LENGTH, messageLength } from "../model/composer";

/**
 * Plain-text message field: Enter sends, Shift+Enter adds a line, an IME composition's Enter only confirms the
 * syllable (R23). Longer input is cut at 500 code points; the counter shows "N / 500" while there is text.
 */
export function MessageTextarea({ value, onChange, onSubmit, disabled = false, label, rows = 1, textareaRef, describedBy, className = "" }: {
  value: string; onChange: (value: string) => void; onSubmit: () => void; disabled?: boolean; label: string; rows?: number;
  textareaRef?: RefObject<HTMLTextAreaElement | null>; describedBy?: string; className?: string;
}) {
  const { t } = useTranslation();
  const counter = useId();
  const length = messageLength(value);
  return <div className={`relative flex min-w-0 flex-1 flex-col ${className}`}>
    <textarea ref={textareaRef} value={value} rows={rows} disabled={disabled} aria-label={label} placeholder={t("message.placeholder")}
      aria-describedby={[length ? counter : null, describedBy].filter(Boolean).join(" ") || undefined}
      onChange={event => onChange([...event.target.value].slice(0, MAX_MESSAGE_LENGTH).join(""))}
      onKeyDown={event => {
        if (!isSendKey({ key: event.key, shiftKey: event.shiftKey, isComposing: event.nativeEvent.isComposing, keyCode: event.nativeEvent.keyCode, altKey: event.altKey, ctrlKey: event.ctrlKey, metaKey: event.metaKey })) return;
        event.preventDefault();
        onSubmit();
      }}
      className="message-input min-h-12 w-full resize-none border border-border bg-bg px-3 py-3 text-sm text-text placeholder:text-text-muted focus:border-primary focus:outline-none disabled:opacity-60" />
    {length ? <span id={counter} className="pointer-events-none absolute bottom-1 right-2 text-xs text-text-muted">{t("message.counter", { count: length })}</span> : null}
  </div>;
}
