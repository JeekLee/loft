import { type CSSProperties, type ReactNode, type RefObject, useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { usePhoneLayout } from "@/shared/lib/media";
import { getTabbables, type OverlayHandle, pushOverlay } from "@/shared/ui/overlay";
import { tokens } from "@/shared/ui/tokens";

/**
 * A modal panel over the world (M22 쪽지함 and 새 쪽지): its own `<body>` child on the overlay stack (the rest is
 * inert, Tab stays inside, Esc and a scrim click close, focus returns; phone Back closes too). Desktop centres a
 * frame of `width`×`height`; the phone layout makes it a bottom sheet with a handle.
 */
export function OverlayPanel({ labelledBy, width, height, onClose, children, initialFocusRef }: {
  labelledBy: string; width: string; height?: string; onClose: () => void; children: ReactNode;
  initialFocusRef?: RefObject<HTMLElement | null>;
}) {
  const phone = usePhoneLayout() !== "desktop";
  const panel = useRef<HTMLDivElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const close = useRef(onClose);
  close.current = onClose;
  const phoneNow = useRef(phone);
  phoneNow.current = phone;
  const overlay = useRef<OverlayHandle | null>(null);
  // FWW m7: register once, with the opener captured on mount as the return target. Crossing the phone breakpoint only
  // turns phone Back on or off; re-registering would recapture focus from inside the panel, move it to the first
  // control and reorder the stack under a nested panel.
  useEffect(() => {
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    document.body.appendChild(container);
    const handle = overlay.current = pushOverlay({
      container, panel: panel.current!, baseLayer: tokens.layer.window, dismissOnBack: phoneNow.current, returnFocus: previous,
      onClose: () => close.current(),
      initialFocus: () => initialFocusRef?.current ?? getTabbables(panel.current!)[0] ?? panel.current,
    });
    return () => { overlay.current = null; handle(); };
  }, [container, initialFocusRef]);
  useEffect(() => { overlay.current?.setDismissOnBack(phone); }, [phone]);
  const frame: CSSProperties = phone
    ? { height: height ? tokens.layout.messages.sheet : undefined, maxHeight: tokens.layout.messages.sheet, boxShadow: tokens.shadow.floating }
    : { width, height, maxWidth: `calc(100vw - ${tokens.spacing[6]})`, maxHeight: `calc(100dvh - ${tokens.spacing[6]})`, boxShadow: tokens.shadow.floating };
  return createPortal(<div className={`fixed inset-0 flex ${phone ? "items-end" : "items-center justify-center"}`}
    style={{ background: `color-mix(in srgb, ${tokens.scrim.window.color} ${tokens.scrim.window.opacity * 100}%, transparent)` }}
    onPointerDown={event => { if (event.target === event.currentTarget) close.current(); }}>
    <div ref={panel} role="dialog" aria-modal="true" aria-labelledby={labelledBy} tabIndex={-1} data-phone-sheet={phone || undefined}
      className={`flex flex-col overflow-hidden border border-border bg-surface font-sans text-text outline-none ${phone ? "w-full border-x-0 border-b-0 border-t-2 border-t-primary" : "border-t-primary"}`} style={frame}>
      {phone ? <div aria-hidden="true" className="mx-auto mt-2 h-1 w-10 shrink-0 bg-border" /> : null}
      {children}
    </div>
  </div>, container);
}
