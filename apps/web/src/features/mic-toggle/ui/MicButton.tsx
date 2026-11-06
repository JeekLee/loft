import { useEffect, useRef } from "react";

import { useMicState, useParticipantMic, useVoice, useVoiceStatus } from "@/entities/voice";
import { useWorldState } from "@/entities/world";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { useTranslation } from "@/shared/lib/i18n";
import { showToast } from "@/shared/ui/toast";

import { isMicShortcut, type MicButtonKind, micButtonView } from "../model/mic-button";
import { MicIcon } from "./MicIcon";

const tone: Record<MicButtonKind, string> = {
  off: "text-text-muted hover:text-text",
  on: "bg-live text-bg",
  speaking: "bg-live text-bg ring-2 ring-live ring-offset-2 ring-offset-surface-raised",
  pending: "bg-live/40 text-text",
  denied: "text-danger",
  unavailable: "cursor-not-allowed text-text-muted opacity-60",
  connecting: "cursor-progress text-text-muted opacity-60",
  voiceUnavailable: "cursor-not-allowed text-text-muted opacity-60",
};

/**
 * The mic toggle next to the emote bar (plan defaults, ruling R9): off on entry, a press (or `M` outside a text
 * field) turns it on — the browser asks for the permission the first time — and off again. No push-to-talk.
 * A refusal crosses the button out and shows the address-bar guidance as a toast and as the tooltip; listening
 * keeps working. The state is the `title` (also the accessible description; not repeated in `aria-describedby`,
 * review V7 M8). While I speak the button gets the `live` ring. Renders nothing without a voice session.
 */
export function MicButton() {
  const { t } = useTranslation();
  const voice = useVoice();
  if (!detectBrowserSupport(globalThis).voice.supported) return <p role="status" className="max-w-32 min-w-0 whitespace-normal text-sm text-text-muted">{t("browserSupport.voiceUnavailable")}</p>;
  if (voice === null) return null;
  return <MicToggle voice={voice} />;
}

function MicToggle({ voice }: { voice: NonNullable<ReturnType<typeof useVoice>> }) {
  const { t } = useTranslation();
  const status = useVoiceStatus();
  const mic = useMicState();
  const selfUserId = useWorldState((s) => s.selfUserId);
  const self = useParticipantMic(selfUserId ?? "");
  const view = micButtonView(status, mic, self);

  const toggle = async () => {
    if (view.inert) return;
    try {
      if (view.pressed) {
        await voice.disableMic();
        return;
      }
      const result = await voice.enableMic();
      if (result === "denied") showToast(t("voice.mic.toast.denied"), "error");
      else if (result === "unavailable") showToast(t("voice.mic.toast.unavailable"), "error");
      else if (result === "error") showToast(t("voice.mic.toast.error"), "error");
    } catch {
      showToast(t("voice.mic.toast.error"), "error");
    }
  };
  const toggleRef = useRef(toggle);
  toggleRef.current = toggle;

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (!isMicShortcut(event, document)) return;
      event.preventDefault();
      void toggleRef.current();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const hint = t(view.hintKey);
  return (
    <div className="rounded-full border border-border bg-surface-raised p-1">
      <button
        type="button"
        aria-label={t("voice.mic.label")}
        aria-pressed={view.pressed}
        aria-disabled={view.inert || undefined}
        aria-busy={view.kind === "pending" || undefined}
        aria-keyshortcuts="M"
        title={hint}
        data-state={view.kind}
        onClick={() => void toggle()}
        className={`flex size-10 items-center justify-center rounded-full transition-colors ${tone[view.kind]}`}
      >
        <MicIcon crossed={view.crossed || view.kind === "off"} />
        <span className="sr-only">{t("voice.mic.label")}</span>
      </button>
    </div>
  );
}
