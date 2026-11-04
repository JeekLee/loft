import type { MicState, ParticipantMic, VoiceStatus } from "@/entities/voice";

/** What the mic button shows (plan default: off on entry, toggle, "권한 없음" after a refusal). */
export type MicButtonKind =
  | "off"
  | "on"
  | "speaking"
  | "pending"
  | "denied"
  | "unavailable"
  /** Voice is still connecting (token, LiveKit): the mic cannot be turned on yet. */
  | "connecting"
  /** The server has no voice (404, flag off), another tab took it, or it is gone: nothing to do here. */
  | "voiceUnavailable";

export type MicButtonView = {
  kind: MicButtonKind;
  /** `aria-pressed`: the mic is on (or turning on). */
  pressed: boolean;
  /** Pressing does nothing (kept focusable with `aria-disabled` so its tooltip can be read). */
  inert: boolean;
  /** The crossed-out icon. */
  crossed: boolean;
  hintKey: `voice.mic.state.${MicButtonKind}`;
};

export function micButtonView(status: VoiceStatus, mic: MicState, self: ParticipantMic): MicButtonView {
  const kind = kindOf(status, mic, self);
  return {
    kind,
    pressed: kind === "on" || kind === "speaking" || kind === "pending",
    inert: kind === "connecting" || kind === "voiceUnavailable" || kind === "unavailable",
    crossed: kind === "denied" || kind === "unavailable" || kind === "voiceUnavailable",
    hintKey: `voice.mic.state.${kind}`,
  };
}

function kindOf(status: VoiceStatus, mic: MicState, self: ParticipantMic): MicButtonKind {
  // The device itself is missing: says so whatever the connection does.
  if (mic === "unavailable") return "unavailable";
  if (status === "unavailable" || status === "replaced") return "voiceUnavailable";
  // A refusal stays visible until the next try (it says what to do), also while reconnecting.
  if (mic === "denied") return "denied";
  if (status !== "connected") return "connecting";
  if (mic === "pending") return "pending";
  if (mic === "on") return self === "speaking" ? "speaking" : "on";
  return "off";
}

/** Typing in a field, or a modal dialog is open: `M` is a letter there, not the mic shortcut. */
export function isMicShortcut(event: KeyboardEvent, doc: Document): boolean {
  if (event.code !== "KeyM" || event.repeat || event.isComposing) return false;
  if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || event.defaultPrevented) return false;
  const target = event.target;
  if (target instanceof HTMLElement) {
    if (target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName)) return false;
    if (target.closest("[contenteditable='true'], [role='menu']") !== null) return false;
  }
  return doc.querySelector("[aria-modal='true']") === null;
}
