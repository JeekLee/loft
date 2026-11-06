import { useEffect, useMemo, useState } from "react";

import { usePerform, usePerformState } from "@/entities/perform";
import { useVoice } from "@/entities/voice";
import { useWorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { SpeechIcon } from "@/shared/ui/icons";
import { showToast } from "@/shared/ui/toast";

import { createTalkbackHold } from "../model/hold";

/** Same typing/modifier/modal guard as M; keyup always releases, even after focus moves into a field. */
export function isTalkbackShortcut(event: KeyboardEvent, doc: Document) {
  if (event.code !== "KeyT" || event.repeat || event.isComposing || event.defaultPrevented) return false;
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return false;
  const target = event.target;
  if (
    target instanceof HTMLElement &&
    (target.isContentEditable ||
      ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName) ||
      target.closest("[contenteditable='true'], [role='menu']"))
  )
    return false;
  return doc.querySelector("[aria-modal='true']") === null;
}

export function TalkbackButton({ compact = false, labelled = false }: { compact?: boolean; labelled?: boolean }) {
  const perform = usePerform();
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  const voice = useVoice();
  const inStudio = useWorldState((s) => s.studio !== null);
  if (!features.perform || !perform || !voice || !inStudio || stage?.performerUserId === self) return null;
  return <HoldButton compact={compact} labelled={labelled} key={stage?.itemId ?? "idle"} enabled={stage?.talkbackEnabled ?? false} hasStage={stage !== null} perform={perform} voice={voice} />;
}

function HoldButton({
  compact,
  labelled,
  enabled,
  hasStage,
  perform,
  voice,
}: {
  compact: boolean;
  labelled: boolean;
  enabled: boolean;
  hasStage: boolean;
  perform: NonNullable<ReturnType<typeof usePerform>>;
  voice: NonNullable<ReturnType<typeof useVoice>>;
}) {
  const { t } = useTranslation();
  const [pressed, setPressed] = useState(false);
  const hold = useMemo(
    () =>
      createTalkbackHold({
        acquire: () => voice.acquireMicLease("talkback"),
        feedback: (result, phase) => {
          recordClientEvent("perform_talkback_mic_failed", { result, phase });
          showToast(t(`voice.mic.toast.${result}`), "error");
        },
        send: (holding) => {
          perform.hold(holding);
          setPressed(holding);
        },
      }),
    [perform, voice, t],
  );
  useEffect(() => {
    const down = (event: KeyboardEvent) => {
      if (!enabled || !isTalkbackShortcut(event, document)) return;
      event.preventDefault();
      hold.press();
    };
    const up = (event: KeyboardEvent) => {
      if (event.code === "KeyT") hold.release();
    };
    const release = () => hold.release();
    const visibility = () => {
      if (document.visibilityState !== "visible") release();
    };
    window.addEventListener("keydown", down);
    window.addEventListener("keyup", up);
    window.addEventListener("blur", release);
    window.addEventListener("pointerup", release);
    window.addEventListener("pointercancel", release);
    document.addEventListener("visibilitychange", visibility);
    if (!enabled) release();
    return () => {
      window.removeEventListener("keydown", down);
      window.removeEventListener("keyup", up);
      window.removeEventListener("blur", release);
      window.removeEventListener("pointerup", release);
      window.removeEventListener("pointercancel", release);
      document.removeEventListener("visibilitychange", visibility);
      release();
    };
  }, [enabled, hold]);
  return (
    <button
      type="button"
      aria-label={t("perform.talkback.button")}
      aria-pressed={pressed}
      aria-disabled={!enabled}
      aria-keyshortcuts="T"
      title={t(enabled ? "perform.talkback.hint" : hasStage ? "perform.talkback.disabled" : "perform.talkback.noPerform")}
      onPointerDown={(event) => {
        if (!enabled || event.button !== 0) return;
        event.preventDefault();
        hold.press();
      }}
      onKeyDown={(event) => {
        if (enabled && !event.repeat && (event.key === " " || event.key === "Enter")) {
          event.preventDefault();
          hold.press();
        }
      }}
      onKeyUp={(event) => {
        if (event.key === " " || event.key === "Enter") hold.release();
      }}
      onBlur={() => hold.release()}
      className={`min-h-10 rounded-full border border-border px-3 text-sm ${pressed ? "bg-live text-bg" : "bg-surface-raised text-text"} ${!enabled ? "opacity-60" : ""}`}
    >
      {labelled ? <><SpeechIcon /><span>{t("shell.talkback")}</span></> : t(compact ? "shell.talkback" : "perform.talkback.button")}
    </button>
  );
}
