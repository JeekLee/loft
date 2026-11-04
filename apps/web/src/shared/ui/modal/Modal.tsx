import { type KeyboardEvent, type ReactNode, type RefObject, useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";

import { useTranslation } from "@/shared/lib/i18n";

type ModalProps = {
  title: string;
  onClose: () => void;
  children: ReactNode;
  /** Gets the focus on open; default: the first focusable element inside. */
  initialFocusRef?: RefObject<HTMLElement | null>;
};

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/**
 * Modal dialog: rendered into its own `<body>` child, with every other `<body>` child made `inert` while
 * it is open (not focusable, clickable or read by screen readers — M1's dialog only trapped Tab, review U7 M8).
 * Focus moves in on open, Tab cycles inside, Escape and a backdrop click close, and focus goes back to
 * whatever had it before. Mount it to open, unmount it to close.
 */
export function Modal({ title, onClose, children, initialFocusRef }: ModalProps) {
  const { t } = useTranslation();
  const titleId = useId();
  const panelRef = useRef<HTMLDivElement>(null);
  const [container] = useState(() => document.createElement("div"));
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    document.body.appendChild(container);
    const madeInert: Element[] = [];
    for (const child of document.body.children) {
      if (child === container || child.hasAttribute("inert")) continue;
      child.setAttribute("inert", "");
      madeInert.push(child);
    }
    const first = initialFocusRef?.current ?? panelRef.current?.querySelector<HTMLElement>(FOCUSABLE);
    (first ?? panelRef.current)?.focus();
    // Escape on the document, not only on the panel: if the focus ever falls to <body> (e.g. the focused
    // control went away), Escape must still close the dialog.
    const onDocumentKeyDown = (event: globalThis.KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented) return;
      event.preventDefault();
      onCloseRef.current();
    };
    document.addEventListener("keydown", onDocumentKeyDown);
    return () => {
      document.removeEventListener("keydown", onDocumentKeyDown);
      for (const child of madeInert) child.removeAttribute("inert");
      container.remove();
      previousFocus?.focus();
    };
  }, [container, initialFocusRef]);

  // Escape is handled on the document (above); here only Tab is kept inside.
  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key !== "Tab") return;
    const focusable = [...(panelRef.current?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? [])];
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (!first || !last) {
      event.preventDefault();
      return;
    }
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  };

  return createPortal(
    <div
      data-testid="modal-backdrop"
      className="fixed inset-0 z-20 flex items-center justify-center bg-bg/80 p-4"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onCloseRef.current();
      }}
    >
      <div
        ref={panelRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        onKeyDown={onKeyDown}
        className="flex max-h-full w-full max-w-md flex-col gap-4 overflow-y-auto rounded-lg border border-border bg-surface-raised p-5"
      >
        <div className="flex items-center justify-between gap-3">
          <h2 id={titleId} className="font-pixel text-lg text-text">
            {title}
          </h2>
        </div>
        {children}
        <button
          type="button"
          onClick={() => onCloseRef.current()}
          className="min-h-10 self-end rounded-lg border border-border px-4 text-sm text-text hover:border-primary"
        >
          {t("common.close")}
        </button>
      </div>
    </div>,
    container,
  );
}
