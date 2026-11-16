import { useMessageBadge } from "@/entities/message";
import { closeMessages, openMessages, useMessagesWindow } from "@/features/game-shell";
import { useTranslation } from "@/shared/lib/i18n";
import { CountBadge } from "@/shared/ui/count-badge";

/** Pixel envelope from the approved mockup (⑤). */
const ENVELOPE = "M0 2h10v1H0zM0 3h1v6H0zM9 3h1v6H9zM1 8h8v1H1zM2 4h2v1H2zM1 3h1v1H1zM4 5h2v1H4zM6 4h2v1H6zM8 3h1v1H8z";

/** ✉ left of the bell (R21): conversations with unread messages, the bell's 9+/0 rules. Opens a modal dialog (M4). */
export function MessagesHudButton() {
  const { t } = useTranslation();
  const count = useMessageBadge();
  const { open } = useMessagesWindow();
  return <button type="button" aria-label={t("message.hudButton", { count })} aria-haspopup="dialog" onClick={() => (open ? closeMessages() : openMessages())}
    className={`relative flex size-12 items-center justify-center border bg-surface text-text hover:border-primary ${open ? "border-primary" : "border-border"}`}>
    <svg aria-hidden="true" className="size-5" viewBox="0 0 10 10" shapeRendering="crispEdges" fill="currentColor"><path d={ENVELOPE} /></svg>
    <CountBadge count={count} />
  </button>;
}
