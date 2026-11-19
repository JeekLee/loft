const DISMISSED_KEY = "loft.voice.bluetooth-mic-tip.dismissed";

/** Page memory also bounds the tip when storage is disabled or unavailable. */
export function createMicTipMemory(storage: () => Pick<Storage, "getItem" | "setItem">) {
  let shown = false;
  return {
    claim() {
      if (shown) return false;
      try { if (storage().getItem(DISMISSED_KEY) === "1") return false; } catch { /* Best effort. */ }
      shown = true;
      return true;
    },
    dismiss() {
      shown = true;
      try { storage().setItem(DISMISSED_KEY, "1"); } catch { /* Page memory still applies. */ }
    },
  };
}
export const micTipMemory = createMicTipMemory(() => localStorage);

export async function hasBluetoothInput(selectedInputId: string | null): Promise<boolean> {
  try {
    const devices = await navigator.mediaDevices.enumerateDevices();
    // With the default input selected, only the default alias identifies the active input.
    return devices.some(device => device.kind === "audioinput" &&
      device.deviceId === (selectedInputId ?? "default") && /bluetooth|bt/i.test(device.label));
  } catch { return false; }
}
