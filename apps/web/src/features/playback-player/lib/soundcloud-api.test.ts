// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
afterEach(() => { document.head.innerHTML = ""; vi.unstubAllGlobals(); vi.useRealTimers(); vi.resetModules(); });
describe("SoundCloud script loader", () => {
  it("shares one async script and promise", async () => {
    vi.resetModules();
    const { loadSoundCloudApi } = await import("./soundcloud-api");
    const first = loadSoundCloudApi();
    expect(loadSoundCloudApi()).toBe(first);
    const script = document.querySelector("script")!;
    expect(script.async).toBe(true);
    expect(document.querySelectorAll("script")).toHaveLength(1);
    const api = { Widget: {} };
    Object.assign(window, { SC: api });
    script.dispatchEvent(new Event("load"));
    expect(await first).toBe(api);
    delete (window as unknown as { SC?: unknown }).SC;
  });
  it("caches script failures as rejections", async () => {
    vi.resetModules();
    const { loadSoundCloudApi } = await import("./soundcloud-api");
    const promise = loadSoundCloudApi();
    const failure = expect(promise).rejects.toThrow("SoundCloud API unavailable");
    document.querySelector("script")!.dispatchEvent(new Event("error"));
    await failure;
    expect(loadSoundCloudApi()).toBe(promise);
  });
});
