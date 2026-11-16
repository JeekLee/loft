import { useRef, useState } from "react";
import { messageErrorKey, messageRefusalKey, type ConversationSummary, type SentMessage } from "@/entities/message";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { useSendMessage } from "../model/use-send-message";
import { MessageTextarea } from "./MessageTextarea";

/**
 * The thread's input. A standing refusal (`canSend/refusal`, R10) shows before typing and disables it; a refused
 * send shows its copy (R24). No optimistic bubble: the sent message comes from the server answer.
 */
export function Composer({ recipientId, conversation, onSent }: { recipientId: string; conversation: ConversationSummary | null; onSent?: (sent: SentMessage) => void }) {
  const { t } = useTranslation();
  const [text, setText] = useState("");
  const send = useSendMessage();
  const field = useRef<HTMLTextAreaElement>(null);
  const standing = conversation && !conversation.canSend ? conversation.refusal : null;
  const submit = () => {
    if (standing || send.isPending || !text.trim()) return;
    send.mutate({ recipientId, body: text }, { onSuccess: sent => { setText(""); onSent?.(sent); field.current?.focus(); } });
  };
  const refusal = standing ? t(messageRefusalKey(standing)) : send.isError ? t(messageErrorKey(send.error)) : null;
  return <div className="flex flex-col gap-2 border-t border-border px-3 py-3">
    {refusal ? <p role="alert" className="text-sm text-danger" style={{ wordBreak: "keep-all" }}>{refusal}</p> : null}
    <div className="flex items-end gap-2">
      <MessageTextarea textareaRef={field} value={text} onChange={value => { setText(value); if (send.isError) send.reset(); }} onSubmit={submit} disabled={!!standing} label={t("message.placeholder")} />
      <button type="button" onClick={submit} disabled={!!standing || send.isPending || !text.trim()} className={`${buttonClass("primary")} min-h-12 shrink-0`}>{t("message.send")}</button>
    </div>
  </div>;
}
