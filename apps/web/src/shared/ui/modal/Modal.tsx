import {
  type CSSProperties,
  type ReactNode,
  type RefObject,
  useEffect,
  useId,
  useRef,
  useState,
} from "react";
import { createPortal } from "react-dom";

import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { getTabbables, pushOverlay } from "@/shared/ui/overlay";
import "./modal.css";
import { tokens, layer } from "@/shared/ui/tokens";

type ModalProps = {
  title: string;
  /** Optional grouped header details; existing modal structure is unchanged by default. */
  headerDetail?: { leading: ReactNode; subtitle: string; trailing?: ReactNode; handle?: boolean };
  hideCloseButton?: boolean;
  /** Opt-in phone bottom sheet for library folder/add workflows. */
  phoneSheet?: boolean;
  maxWidth?: CSSProperties["maxWidth"];
  height?: CSSProperties["height"];
  closeInHeader?: boolean;
  onClose: () => void;
  children: ReactNode;
  /** Gets the focus on open; default: the first focusable element inside. */
  initialFocusRef?: RefObject<HTMLElement | null>;
};

/**
 * Modal dialog: rendered into its own `<body>` child, with every other `<body>` child made `inert` while
 * it is open (not focusable, clickable or read by screen readers — M1's dialog only trapped Tab, review U7 M8).
 * Focus moves in on open, Tab cycles inside, Escape and a backdrop click close, and focus goes back to
 * whatever had it before. Mount it to open, unmount it to close.
 */
export function Modal({
  title,
  headerDetail,
  hideCloseButton = false,
  phoneSheet = false,
  maxWidth,
  height,
  closeInHeader = false,
  onClose,
  children,
  initialFocusRef,
}: ModalProps) {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const titleId = useId();
  const panelRef = useRef<HTMLDivElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    const previousFocus =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    document.body.appendChild(container);
    return pushOverlay({
      container,
      dismissOnBack: phone,
      panel: panelRef.current!,
      baseLayer: layer.panel,
      onClose: () => onCloseRef.current(),
      initialFocus: () =>
        initialFocusRef?.current ??
        getTabbables(panelRef.current!)[0] ??
        panelRef.current,
      returnFocus: previousFocus,
    });
  }, [container, initialFocusRef, phone]);

  return createPortal(
    <div
      data-testid="modal-backdrop"
      data-phone-modal={phone || undefined}
      data-phone-sheet={phone && phoneSheet || undefined}
      style={{ "--modal-target": tokens.layout.phone.target, "--modal-input-size": tokens.font.size.base[0] } as CSSProperties}
      className="fixed inset-0 z-20 flex items-center justify-center bg-bg/80 p-4"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onCloseRef.current();
      }}
    >
      <div
        ref={panelRef}
        style={{ maxWidth: phone && phoneSheet ? undefined : maxWidth, height: phone ? undefined : height }}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        className="flex max-h-full w-full max-w-md flex-col gap-4 overflow-y-auto rounded-lg border border-border bg-surface-raised p-5"
      >
        {phone && phoneSheet && headerDetail?.handle ? <div data-sheet-handle aria-hidden="true" className="h-1 w-10 self-center rounded-lg bg-border" /> : null}
        <div className="flex items-center justify-between gap-3">
          {headerDetail ? <div className="flex min-w-0 items-center gap-3">
            {headerDetail.leading}
            <div className="min-w-0"><h2 id={titleId} className="font-sans font-semibold text-lg text-text">{title}</h2><p className="text-xs text-text-muted">{headerDetail.subtitle}</p></div>
          </div> : <h2 id={titleId} className="font-sans font-semibold text-lg text-text">
            {title}
          </h2>}
          {headerDetail?.trailing}
          {closeInHeader && !hideCloseButton ? <button type="button" aria-label={t("common.close")} className="min-h-12 min-w-12 border border-border p-2" onClick={() => onCloseRef.current()}><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20"><path d="M5 5l14 14M5 19L19 5" stroke="currentColor" fill="none" /></svg></button> : null}
        </div>
        {children}
        {hideCloseButton || closeInHeader ? null : (
        <button
          type="button"
          onClick={() => onCloseRef.current()}
          className="min-h-10 self-end rounded-lg border border-border px-4 text-sm text-text hover:border-primary"
        >
          {t("common.close")}
        </button>
        )}
      </div>
    </div>,
    container,
  );
}
