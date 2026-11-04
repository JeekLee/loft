// @vitest-environment jsdom
import { describe, expect, it, vi } from "vitest";

import { createBrowserInputDevices } from "./media-devices";

const fakeMedia = (getUserMedia: () => Promise<MediaStream>) =>
  ({
    getUserMedia: vi.fn(getUserMedia),
    enumerateDevices: vi.fn(async () => []),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }) as unknown as MediaDevices;

describe("createBrowserInputDevices.requestPermission", () => {
  it("granted: the probe track is stopped at once", async () => {
    const stop = vi.fn();
    const devices = createBrowserInputDevices(fakeMedia(async () => ({ getTracks: () => [{ stop }] }) as unknown as MediaStream));
    expect(await devices.requestPermission()).toBe("granted");
    expect(stop).toHaveBeenCalledTimes(1);
  });

  it("denied on NotAllowedError, unavailable on a missing device or no mediaDevices", async () => {
    const denied = createBrowserInputDevices(fakeMedia(() => Promise.reject(new DOMException("no", "NotAllowedError"))));
    expect(await denied.requestPermission()).toBe("denied");
    const missing = createBrowserInputDevices(fakeMedia(() => Promise.reject(new DOMException("no", "NotFoundError"))));
    expect(await missing.requestPermission()).toBe("unavailable");
    expect(await createBrowserInputDevices(undefined).requestPermission()).toBe("unavailable");
  });
});
