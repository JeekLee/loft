import { type CSSProperties, type KeyboardEvent, useEffect, useRef } from "react";
import { EmoteBar } from "@/features/emote-bar";
import { BubbleInput } from "@/features/bubble-input";
import { openInventory } from "@/features/game-shell";
import { MicButton } from "@/features/mic-toggle";
import { TalkbackButton } from "@/features/talkback";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { BagIcon } from "@/shared/ui/icons";
import { tokens } from "@/shared/ui/tokens";

/** Arrow navigation supplements normal Tab, including the existing emoji toolbar. */
function navigate(event: KeyboardEvent<HTMLDivElement>) {
  if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
  const buttons = [...event.currentTarget.querySelectorAll<HTMLButtonElement>("button:not(:disabled)")];
  const current = buttons.indexOf(event.target as HTMLButtonElement);
  if (current < 0) return;
  event.preventDefault();
  event.stopPropagation();
  const next = event.key === "Home" ? 0 : event.key === "End" ? buttons.length - 1 : (current + (event.key === "ArrowRight" ? 1 : -1) + buttons.length) % buttons.length;
  buttons[next]?.focus();
}
export function QuickBar() {
  const { t } = useTranslation();
  const row = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = row.current;
    if (!element) return;
    const update = () => {
      const buttons = [...element.querySelectorAll<HTMLButtonElement>("button:not(:disabled)")];
      const active = buttons.find(button => button === document.activeElement) ?? buttons.find(button => button.tabIndex === 0) ?? buttons[0];
      buttons.forEach(button => { button.tabIndex = button === active ? 0 : -1; });
      if (active === document.activeElement) active?.scrollIntoView?.({ block: "nearest", inline: "nearest" });
    };
    update();
    const observer = new MutationObserver(update);
    observer.observe(element, { childList: true, subtree: true });
    element.addEventListener("focusin", update);
    return () => { observer.disconnect(); element.removeEventListener("focusin", update); };
  }, []);
  return <div className="quick-bar flex max-w-full flex-col items-center gap-2" style={{ "--quick-target": tokens.target.windowControl } as CSSProperties}>
    <div ref={row} role="toolbar" aria-label={t("shell.quickBar")} onKeyDown={navigate} className="quick-bar-row relative flex max-w-full items-start gap-2 border border-border bg-surface p-2" style={{ boxShadow: tokens.shadow.floating }}>
      {features.voice ? <MicButton /> : null}
      <EmoteBar />
      <button type="button" aria-label={t("inventory.title")} aria-keyshortcuts="I" onClick={() => openInventory()} className="flex min-h-12 shrink-0 items-center justify-center border border-border bg-surface-raised px-3 text-text hover:border-primary"><BagIcon /></button>
      {features.voice && features.perform ? <TalkbackButton compact /> : null}
    </div>
    <BubbleInput />
  </div>;
}
