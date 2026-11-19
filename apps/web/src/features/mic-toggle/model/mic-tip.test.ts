import { describe, expect, it, vi } from "vitest";
import { createMicTipMemory, hasBluetoothInput } from "./mic-tip";

describe("mic tip memory", () => {
  it("claims once per page and remembers dismissal across pages", () => {
    const values = new Map<string, string>();
    const storage = () => ({ getItem: (key: string) => values.get(key) ?? null, setItem: (key: string, value: string) => { values.set(key, value); } });
    const memory = createMicTipMemory(storage);
    expect(memory.claim()).toBe(true);
    expect(memory.claim()).toBe(false);
    memory.dismiss();
    expect(createMicTipMemory(storage).claim()).toBe(false);
  });
  it("shows at most once when storage access throws", () => {
    const memory = createMicTipMemory(() => { throw new Error("blocked"); });
    expect(memory.claim()).toBe(true);
    memory.dismiss();
    expect(memory.claim()).toBe(false);
  });
});

it.each([
  ["usb", "Bluetooth headset", true],
  ["usb", "bt headset", true],
  ["usb", "USB microphone", false],
  [null, "Bluetooth headset", false],
])("checks only the selected input %s (%s)", async (selected, label, expected) => {
  vi.stubGlobal("navigator", { mediaDevices: { enumerateDevices: async () => [{ kind: "audioinput", deviceId: "usb", label }] } });
  expect(await hasBluetoothInput(selected)).toBe(expected);
});

it("recognizes the default input alias and ignores enumeration failures", async () => {
  vi.stubGlobal("navigator", { mediaDevices: { enumerateDevices: vi.fn().mockResolvedValueOnce([
    { kind: "audioinput", deviceId: "default", label: "Default - BLUETOOTH" },
  ]).mockRejectedValueOnce(new Error("denied")) } });
  expect(await hasBluetoothInput(null)).toBe(true);
  expect(await hasBluetoothInput(null)).toBe(false);
});
