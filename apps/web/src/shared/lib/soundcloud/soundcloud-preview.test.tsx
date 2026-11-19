// @vitest-environment jsdom
import { act, cleanup, renderHook } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { type LoadSoundCloudPreviewApi, useSoundCloudPreview } from "./soundcloud-preview";

const url = "https://soundcloud.com/forss/flickermood";
afterEach(() => { cleanup(); document.body.innerHTML = ""; vi.restoreAllMocks(); vi.useRealTimers(); });
function host() {
  const element = document.createElement("div"); document.body.append(element); return element;
}
function api() {
  const callbacks = new Map<string, () => void>();
  const Widget = Object.assign(vi.fn(() => ({
    bind: (event: string, cb: () => void) => callbacks.set(event, cb), unbind: vi.fn(), pause: vi.fn(),
    getCurrentSound: (cb: (sound: { title: string }) => void) => cb({ title: "Track" }),
    getDuration: (cb: (duration: number) => void) => cb(120000),
  })), { Events: { READY: "ready", ERROR: "error" } });
  return { Widget, ready: () => callbacks.get("ready")?.() };
}

it("observes fast READY even when api.js takes longer than the widget to load", async () => {
  vi.useFakeTimers();
  const element = host(), sdk = api();
  // Like the real SDK, an SDK loaded after the message cannot cache/replay it.
  let listening = false;
  const append = element.append.bind(element);
  vi.spyOn(element, "append").mockImplementation((...nodes) => {
    append(...nodes);
    setTimeout(() => { if (listening) sdk.ready(); }, 1000);
  });
  const loadApi: LoadSoundCloudPreviewApi = () => new Promise(resolve => setTimeout(() => {
    listening = true; resolve(sdk);
  }, 3000));
  const { result } = renderHook(() => useSoundCloudPreview(url, element, loadApi));
  await act(() => vi.advanceTimersByTimeAsync(2999));
  expect(result.current.kind).toBe("measuring");
  expect(element.querySelector("iframe")).toBeNull();
  await act(() => vi.advanceTimersByTimeAsync(1001));
  expect(result.current).toMatchObject({ kind: "ready", durationMs: 120000 });
});

it("keeps measuring at 19.9 s and fails at 20 s when READY never arrives", async () => {
  vi.useFakeTimers();
  const element = host(), sdk = api();
  const loadApi = async () => sdk;
  const { result } = renderHook(() => useSoundCloudPreview(url, element, loadApi));
  await act(() => vi.advanceTimersByTimeAsync(19900));
  expect(result.current.kind).toBe("measuring");
  await act(() => vi.advanceTimersByTimeAsync(100));
  expect(result.current.kind).toBe("failed");
  act(() => sdk.ready());
  expect(result.current.kind).toBe("failed");
});

it.each(["timeout", "unmount"])("does not start a widget when api.js resolves after %s", async reason => {
  vi.useFakeTimers();
  const element = host(), sdk = api();
  let resolve!: (value: Awaited<ReturnType<LoadSoundCloudPreviewApi>>) => void;
  const loadApi: LoadSoundCloudPreviewApi = () => new Promise(done => { resolve = done; });
  const { result, unmount } = renderHook(() => useSoundCloudPreview(url, element, loadApi));
  if (reason === "timeout") {
    await act(() => vi.advanceTimersByTimeAsync(20000));
    expect(result.current.kind).toBe("failed");
  } else unmount();
  await act(async () => resolve(sdk));
  expect(element.querySelector("iframe")).toBeNull();
  expect(sdk.Widget).not.toHaveBeenCalled();
});
