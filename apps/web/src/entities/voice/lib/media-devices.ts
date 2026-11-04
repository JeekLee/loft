import type { InputDevices } from "../model/ports";

/**
 * Audio inputs from `navigator.mediaDevices` without prompting: `enumerateDevices` only (labels stay empty until
 * the first mic permission, which `enableMic()` asks for). Missing in insecure contexts → `available()` is false.
 */
export function createBrowserInputDevices(mediaDevices: MediaDevices | undefined = globalThis.navigator?.mediaDevices): InputDevices {
  return {
    available: () => mediaDevices !== undefined && typeof mediaDevices.getUserMedia === "function",
    async list() {
      if (!mediaDevices) return [];
      const all = await mediaDevices.enumerateDevices();
      return all.filter((d) => d.kind === "audioinput").map((d) => ({ deviceId: d.deviceId, label: d.label }));
    },
    onChange(listener) {
      if (!mediaDevices) return () => {};
      mediaDevices.addEventListener("devicechange", listener);
      return () => mediaDevices.removeEventListener("devicechange", listener);
    },
  };
}
