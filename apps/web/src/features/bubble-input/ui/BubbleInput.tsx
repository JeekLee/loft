import { type KeyboardEvent, useEffect, useId, useRef, useState } from "react";

import { codePointLength, MAX_BUBBLE_LENGTH, useWorld } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { SpeechIcon } from "@/shared/ui/icons";
import { createRateLimiter } from "@/shared/lib/rate-limit";

/** Server limit: 2 bubbles per second per person (plan); mirrored so people see a message, not a server error. */
const CHAT_PER_SECOND = 2;

const INTERACTIVE = "input, textarea, select, button, a[href], [contenteditable=''], [contenteditable='true'], [role='dialog']";

/** Enter on the page itself (or the map canvas) opens the input; Enter on a control keeps its own meaning. */
function isPageEnter(event: globalThis.KeyboardEvent): boolean {
  if (event.key !== "Enter" || event.isComposing || event.defaultPrevented) return false;
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return false;
  // Never under a modal dialog: Enter that lands on <body> behind an open dialog is not for the map.
  if (document.querySelector("[aria-modal='true']")) return false;
  const target = event.target;
  return !(target instanceof Element && target.closest(INTERACTIVE));
}

const clamp = (text: string) => [...text].slice(0, MAX_BUBBLE_LENGTH).join("");

/**
 * The one-line speech bubble input under the map. Enter opens it (or the button, for touch), Enter sends,
 * Esc closes. Up to 80 characters (code points, as the server counts). No optimistic bubble: what shows
 * over the avatar is the server's ChatBubble echo (every floor broadcast reaches the sender too), so the
 * screen never shows a message the server dropped. No history: a sent message is gone from here.
 */
export function BubbleInput() {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const world = useWorld();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState("");
  const [problem, setProblem] = useState<"tooFast" | "offline" | null>(null);
  const restoreFocus = useRef(false);
  const [limiter] = useState(() => createRateLimiter({ max: CHAT_PER_SECOND, windowMs: 1000, now: world.now }));
  const inputRef = useRef<HTMLInputElement>(null);
  const openButtonRef = useRef<HTMLButtonElement>(null);
  const counterId = useId();

  useEffect(() => {
    const onKeyDown = (event: globalThis.KeyboardEvent) => {
      if (!isPageEnter(event)) return;
      event.preventDefault();
      setOpen(true);
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, []);

  useEffect(() => {
    if (open) inputRef.current?.focus();
    else if (restoreFocus.current) {
      // The open button mounts only after the close, so focus it here.
      restoreFocus.current = false;
      openButtonRef.current?.focus();
    }
  }, [open]);

  const close = () => {
    setOpen(false);
    setProblem(null);
  };

  const send = () => {
    const trimmed = text.trim();
    if (trimmed.length === 0) {
      setText("");
      close();
      return;
    }
    if (!limiter.canTake()) {
      setProblem("tooFast");
      return;
    }
    // Only a message that actually went out counts against the limit.
    if (!world.sendChat(trimmed)) {
      setProblem("offline");
      return;
    }
    limiter.take();
    setText("");
    close();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    // Korean (and any IME) input: Enter that ends a composition must not send half a word.
    if (event.nativeEvent.isComposing || event.keyCode === 229) return;
    if (event.key === "Enter") {
      event.preventDefault();
      send();
    } else if (event.key === "Escape") {
      event.preventDefault();
      restoreFocus.current = true;
      close();
    }
  };

  if (!open) {
    return (
      <button
        ref={openButtonRef}
        type="button"
        onClick={() => setOpen(true)}
        className="flex min-h-10 items-center gap-2 rounded-full border border-border bg-surface-raised px-4 text-sm text-text-muted transition-colors hover:border-primary hover:text-text"
      >
        {phone ? <SpeechIcon /> : <span aria-hidden="true">💬</span>}
        <span>{t("world.bubble.open")}</span>
      </button>
    );
  }

  const length = codePointLength(text);
  return (
    <div data-speech-composer className="flex w-full flex-col gap-1">
      <div className="flex min-h-10 w-full items-center gap-2 rounded-full border border-primary bg-surface-raised py-1 pl-4 pr-1">
        <input
          ref={inputRef}
          type="text"
          value={text}
          onChange={(event) => {
            setText(clamp(event.target.value));
            setProblem(null);
          }}
          onKeyDown={onKeyDown}
          aria-label={t("world.bubble.label")}
          aria-describedby={counterId}
          placeholder={t("world.bubble.placeholder")}
          enterKeyHint="send"
          autoComplete="off"
          className="min-w-0 flex-1 bg-transparent text-sm text-text outline-none placeholder:text-text-muted"
        />
        <span id={counterId} className={`shrink-0 text-xs tabular-nums ${length >= MAX_BUBBLE_LENGTH ? "text-warm" : "text-text-muted"}`}>
          {t("world.bubble.counter", { count: length, max: MAX_BUBBLE_LENGTH })}
        </span>
        <button
          type="button"
          onClick={send}
          className="min-h-10 shrink-0 rounded-full bg-primary px-4 text-sm font-semibold text-primary-on hover:brightness-110"
        >
          {t("world.bubble.send")}
        </button>
      </div>
      <p role="status" className="min-h-4 px-4 text-xs text-warm">
        {problem === "tooFast" ? t("world.bubble.tooFast") : problem === "offline" ? t("world.offline") : ""}
      </p>
    </div>
  );
}
