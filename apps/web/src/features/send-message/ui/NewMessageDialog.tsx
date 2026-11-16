import { useQueryClient } from "@tanstack/react-query";
import { useId, useRef, useState } from "react";
import { conversationWithQueryOptions, messageApi, messageErrorKey, messageRefusalKey, type Counterpart } from "@/entities/message";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { OverlayPanel } from "@/shared/ui/overlay-panel";
import { tokens } from "@/shared/ui/tokens";
import { parseHandle } from "../model/composer";
import { useSendMessage } from "../model/use-send-message";
import { MessageTextarea } from "./MessageTextarea";

type Lookup = { handle: string; counterpart: Counterpart; refusal: string | null } | { handle: string; error: string };

/**
 * 새 쪽지 (mockup ④): find the recipient by exact 닉네임#태그 (R10, no list), show who it is and a standing refusal,
 * then 내용 + 보내기. The lookup runs on Enter or leaving the field, and again on 보내기 when the handle changed.
 */
export function NewMessageDialog({ onClose, onSent }: { onClose: () => void; onSent: (conversationId: string) => void }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const titleId = useId(), helpId = useId(), resultId = useId();
  const recipientField = useRef<HTMLInputElement>(null);
  const [handle, setHandle] = useState("");
  const [body, setBody] = useState("");
  const [lookup, setLookup] = useState<Lookup | null>(null);
  const [looking, setLooking] = useState(false);
  const send = useSendMessage();
  const current = lookup?.handle === handle.trim() ? lookup : null;

  const find = async (): Promise<Lookup | null> => {
    const value = handle.trim();
    if (!value) return null;
    if (lookup?.handle === value) return lookup;
    const parsed = parseHandle(value);
    if (!parsed) { const result = { handle: value, error: t("message.compose.format") }; setLookup(result); return result; }
    setLooking(true);
    try {
      const { counterpart } = await messageApi.recipient(`${parsed.name}#${parsed.tag}`);
      const { conversation } = await client.fetchQuery(conversationWithQueryOptions(counterpart.userId));
      const result = { handle: value, counterpart, refusal: conversation && !conversation.canSend ? conversation.refusal : null };
      setLookup(result);
      return result;
    } catch (error) {
      const result = { handle: value, error: t(messageErrorKey(error)) };
      setLookup(result);
      return result;
    } finally {
      setLooking(false);
    }
  };
  const submit = async () => {
    if (send.isPending || looking || !body.trim()) return;
    const found = await find();
    if (!found || "error" in found || found.refusal) return;
    send.mutate({ recipientId: found.counterpart.userId, body }, { onSuccess: sent => onSent(sent.conversation.id) });
  };
  const status = current && "error" in current ? current.error : current?.refusal ? t(messageRefusalKey(current.refusal)) : send.isError ? t(messageErrorKey(send.error)) : null;

  return <OverlayPanel labelledBy={titleId} width={tokens.layout.messages.dialog} onClose={onClose} initialFocusRef={recipientField}>
    <header className="flex min-h-16 shrink-0 items-center gap-3 border-b border-border px-5">
      <h2 id={titleId} className="text-lg font-semibold">{t("message.compose.title")}</h2>
      <button type="button" onClick={onClose} className={`${buttonClass("secondary")} ml-auto min-h-12`}>{t("message.compose.cancel")}</button>
    </header>
    <form className="flex min-h-0 flex-col gap-3 overflow-y-auto px-5 py-5" onSubmit={event => { event.preventDefault(); void submit(); }}>
      <label className="flex flex-col gap-2 text-sm text-text-muted">{t("message.compose.recipient")}
        <input ref={recipientField} value={handle} autoComplete="off" spellCheck={false} placeholder={t("message.compose.recipientPlaceholder")}
          aria-describedby={`${helpId}${current ? ` ${resultId}` : ""}`} aria-invalid={current && "error" in current ? true : undefined}
          onChange={event => { setHandle(event.target.value); if (send.isError) send.reset(); }}
          onBlur={() => void find()}
          onKeyDown={event => { if (event.key === "Enter" && !event.nativeEvent.isComposing && event.nativeEvent.keyCode !== 229) { event.preventDefault(); void find(); } }}
          className="min-h-12 border border-border bg-bg px-3 text-base text-text placeholder:text-text-muted focus:border-primary focus:outline-none" />
      </label>
      <p id={helpId} className="text-xs text-text-muted" style={{ wordBreak: "keep-all" }}>{t("message.compose.help")}</p>
      {current && "counterpart" in current ? <p id={resultId} data-recipient className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-semibold">{current.counterpart.displayName}<span className="text-primary">#{current.counterpart.tag}</span></span>
        {current.counterpart.friend ? null : <span className="border border-border px-1 text-xs text-text-muted">{t("message.notFriend")}</span>}
      </p> : null}
      {status ? <p role="alert" id={current && "error" in current ? resultId : undefined} className="text-sm text-danger" style={{ wordBreak: "keep-all" }}>{status}</p> : null}
      <div className="flex flex-col gap-2 text-sm text-text-muted">
        <span aria-hidden="true">{t("message.compose.body")}</span>
        <MessageTextarea value={body} onChange={value => { setBody(value); if (send.isError) send.reset(); }} onSubmit={() => void submit()} rows={5} label={t("message.compose.body")} />
      </div>
      <button type="submit" disabled={send.isPending || looking || !body.trim() || !!(current && ("error" in current || current.refusal))} className={`${buttonClass("primary")} min-h-12 self-end`}>{t("message.send")}</button>
    </form>
  </OverlayPanel>;
}
