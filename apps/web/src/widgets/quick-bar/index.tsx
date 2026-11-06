import { type CSSProperties, type KeyboardEvent, useEffect, useRef, useState } from "react";
import { EmoteBar } from "@/features/emote-bar";
import { BubbleInput } from "@/features/bubble-input";
import { openInventory } from "@/features/game-shell";
import { MicButton } from "@/features/mic-toggle";
import { TalkbackButton } from "@/features/talkback";
import { features } from "@/shared/config/features";
import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { BagIcon, SmileIcon } from "@/shared/ui/icons";
import { Modal } from "@/shared/ui/modal";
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
  const phone = usePhoneLayout() !== "desktop";
  const [typing, setTyping] = useState(false);
  const [emotesOpen, setEmotesOpen] = useState(false);
  const row = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const element = row.current;
    if (!element) return;
    const update = () => {
      if (!element.parentElement?.querySelector("input")) setTyping(false);
      const buttons = [...element.querySelectorAll<HTMLButtonElement>("button:not(:disabled)")];
      const active = buttons.find(button => button === document.activeElement) ?? buttons.find(button => button.tabIndex === 0) ?? buttons[0];
      buttons.forEach(button => { button.tabIndex = button === active ? 0 : -1; });
      if (active === document.activeElement) active?.scrollIntoView?.({ block: "nearest", inline: "nearest" });
    };
    update();
    const observer = new MutationObserver(update);
    observer.observe(element.parentElement ?? element, { childList: true, subtree: true });
    element.addEventListener("focusin", update);
    return () => { observer.disconnect(); element.removeEventListener("focusin", update); };
  }, []);
  return <div data-phone-quick={phone || undefined} data-typing={phone && typing || undefined} onFocusCapture={event => { if (event.target instanceof HTMLInputElement) setTyping(true); }} onBlurCapture={event => { if (!(event.relatedTarget instanceof Node && event.currentTarget.querySelector("[data-speech-composer]")?.contains(event.relatedTarget))) setTyping(false); }} className="quick-bar flex max-w-full flex-col items-center gap-2" style={{ "--quick-icon": tokens.spacing[6], "--quick-shortcut-gap": tokens.spacing[1], "--quick-font": tokens.font.size.xs[0], "--quick-button-bg": tokens.color.surface.raised, "--quick-shadow": tokens.shadow.floating, "--quick-desktop-button": tokens.spacing[12], "--quick-target": phone ? tokens.layout.phone.target : tokens.target.windowControl, "--quick-phone-button": tokens.layout.phone.quickButton } as CSSProperties}>
    <div ref={row} hidden={phone && typing} role="toolbar" aria-label={t("shell.quickBar")} onKeyDown={navigate} className="quick-bar-row relative flex max-w-full items-start gap-2 border border-border bg-surface p-2" style={{ boxShadow: tokens.shadow.floating }}>
      {features.voice ? <MicButton /> : null}
      {phone ? <div className="phone-emote-control">
        <button type="button" aria-label={t("shell.emoteOpen")} aria-expanded={emotesOpen} onClick={() => setEmotesOpen(value => !value)} className="flex min-h-12 items-center justify-center rounded-full border border-border bg-surface-raised px-3 text-text"><SmileIcon /><span>{t("shell.emoteOpen")}</span></button>
        {emotesOpen ? <Modal title={t("shell.emoteOpen")} onClose={() => setEmotesOpen(false)}><EmoteBar onSent={() => setEmotesOpen(false)} /></Modal> : null}
      </div> : <EmoteBar />}
      {!phone ? <>
      <button type="button" aria-label={t("inventory.title")} aria-keyshortcuts="I" onClick={() => openInventory()} className="flex min-h-12 shrink-0 items-center justify-center border border-border bg-surface-raised px-3 text-text hover:border-primary"><BagIcon /><span>{t("shell.bag")}</span></button>
      </> : null}
    </div>
    <BubbleInput />
    {!phone && features.voice && features.perform ? <TalkbackButton compact labelled /> : null}
    {phone ? <div className="phone-quick-tail" hidden={typing}>
      <button type="button" aria-label={t("inventory.title")} aria-keyshortcuts="I" onClick={() => openInventory()} className="flex min-h-12 shrink-0 items-center justify-center border border-border bg-surface-raised px-3 text-text hover:border-primary"><BagIcon /><span>{t("shell.bag")}</span></button>
      {features.voice && features.perform ? <TalkbackButton compact /> : null}
    </div> : null}
  </div>;
}
