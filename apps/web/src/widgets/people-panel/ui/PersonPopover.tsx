import { type ReactNode, useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { AvatarPreview, useAvatarManifest } from "@/entities/avatar";
import { useWorldState } from "@/entities/world";
import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";
import { getTabbables, pushOverlay } from "@/shared/ui/overlay";
import { tokens } from "@/shared/ui/tokens";
import { mapViewport, placePopover } from "../model/popover-placement";
import { PersonActions, RelationChip } from "./PersonActions";

const direction = "down" as const;
export type PersonClick = { userId: string; anchor: { x: number; y: number } };
/** UI lives outside Phaser. Only user identity and the pointer's client anchor cross that boundary. */
export function PersonPopover({ userId, anchor, onClose }: PersonClick & { onClose: () => void }) {
  const { t } = useTranslation();
  const person = useWorldState(s => s.people[userId]);
  const inStudio = useWorldState(s => s.studio !== null);
  const number = useWorldState(s => s.floor?.number);
  const phone = usePhoneLayout() !== "desktop";
  const { data: manifest } = useAvatarManifest();
  useEffect(() => { if (!person) onClose(); }, [person, onClose]);
  if (!person) return null;
  const title = `${person.name}#${person.tag}`;
  const subtitle = t(inStudio ? "friends.person.sameStudio" : "friends.person.sameFloor", { number });
  const avatar = <span className="block size-10 shrink-0 bg-surface" aria-hidden="true">{manifest ? <AvatarPreview compact manifest={manifest} look={person.appearance} direction={direction} label={person.name} /> : null}</span>;
  const actions = <div className="flex flex-col gap-1"><PersonActions person={person} onDone={onClose} sheet={phone} /></div>;
  return phone ? <Modal title={title} phoneSheet hideCloseButton onClose={onClose} headerDetail={{ leading: avatar, subtitle, trailing: <RelationChip userId={userId} notFriend />, handle: true }}>{actions}</Modal>
    : <AvatarPopover anchor={anchor} onClose={onClose} title={title}><div className="flex items-center gap-3 border-b border-border pb-3">{avatar}<div className="min-w-0"><span className="block break-words text-sm font-semibold">{title}</span><span className="text-xs text-text-muted">{subtitle}</span></div><RelationChip userId={userId} notFriend /></div>{actions}</AvatarPopover>;
}
function AvatarPopover({ anchor, onClose, title, children }: { anchor: { x: number; y: number }; onClose: () => void; title: string; children: ReactNode }) {
  const id = useId();
  const panel = useRef<HTMLDivElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const close = useRef(onClose); close.current = onClose;
  const [position, setPosition] = useState({ top: anchor.y, left: anchor.x });
  useLayoutEffect(() => {
    const update = () => {
      const box = panel.current?.getBoundingClientRect();
      // R22: beside the click point, flipped and clamped inside the visible map.
      if (box) setPosition(placePopover(anchor, { width: box.width, height: box.height }, mapViewport()));
    };
    update(); window.addEventListener("resize", update);
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(update);
    if (panel.current) observer?.observe(panel.current);
    return () => { observer?.disconnect(); window.removeEventListener("resize", update); };
  }, [anchor]);
  useEffect(() => {
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    document.body.appendChild(container);
    return pushOverlay({ container, panel: panel.current!, baseLayer: tokens.layer.panel, returnFocus: previous, onClose: () => close.current(), initialFocus: () => getTabbables(panel.current!)[0] ?? panel.current });
  }, [container]);
  return createPortal(<div className="fixed inset-0" onPointerDown={event => { if (event.target === event.currentTarget) close.current(); }}>
    <div ref={panel} role="dialog" aria-modal="true" aria-labelledby={id} tabIndex={-1} style={{ ...position, width: tokens.layout.inventory.detail }} className="fixed flex max-h-full max-w-full flex-col gap-3 overflow-y-auto rounded-lg border border-primary bg-surface-raised p-3 font-sans text-text shadow-lg"><h2 id={id} className="sr-only">{title}</h2>{children}</div>
  </div>, container);
}
