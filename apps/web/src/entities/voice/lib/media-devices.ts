import type { InputDevices } from "../model/ports";

/**
 * Audio inputs from `navigator.mediaDevices` without prompting: `enumerateDevices` only (labels stay empty until
 * the first mic permission, which `enableMic()` or settings' `requestPermission()` asks for). Missing in insecure contexts → `available()` is false.
 */
export function createBrowserInputDevices(mediaDevices: MediaDevices | undefined = globalThis.navigator?.mediaDevices): InputDevices {
  return {
    available: () => mediaDevices !== undefined && typeof mediaDevices.getUserMedia === "function",
    async list() {
      if (!mediaDevices) return [];
      const all = await mediaDevices.enumerateDevices();
      return all.filter((d) => d.kind === "audioinput").map((d) => ({ deviceId: d.deviceId, label: d.label }));
    },
    async requestPermission() {
      if (!mediaDevices || typeof mediaDevices.getUserMedia !== "function") return "unavailable";
      try {
        const stream = await openMicrophoneStream(true, mediaDevices);
        for (const track of stream.getTracks()) track.stop();
        return "granted";
      } catch (error) {
        const name = error instanceof DOMException ? error.name : "";
        return name === "NotAllowedError" || name === "SecurityError" ? "denied" : "unavailable";
      }
    },
    onChange(listener) {
      if (!mediaDevices) return () => {};
      mediaDevices.addEventListener("devicechange", listener);
      return () => mediaDevices.removeEventListener("devicechange", listener);
    },
  };
}

/** Acquire an unpublished input stream. Call only from an explicit user action; callers stop its tracks. */
export function openMicrophoneStream(
  audio: boolean | MediaTrackConstraints = true,
  mediaDevices: MediaDevices | undefined = globalThis.navigator?.mediaDevices,
): Promise<MediaStream> {
  if (!mediaDevices?.getUserMedia) return Promise.reject(new Error("Microphone unavailable"));
  return mediaDevices.getUserMedia({ audio });
}
