// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";
import type { LoadSoundCloudPreviewApi, SoundCloudPreviewSound } from "../model/soundcloud-preview";
import { SoundCloudTab } from "./SoundCloudTab";

afterEach(() => { cleanup(); vi.useRealTimers(); });
function setup({ resolve = async (input: string) => ({ url: input, title: "Track", artworkUrl: null }), duration = 120000, sound = {}, problem = null, error = false, offline = false, checkDetached = false, ready = true }: { ready?: boolean; resolve?: (input: string) => Promise<{ url: string; title: string; artworkUrl: null }>; checkDetached?: boolean; error?: boolean; offline?: boolean; duration?: number; sound?: SoundCloudPreviewSound; problem?: "playback.error.generic" | null } = {}) {
  const add = vi.fn();
  const Widget = Object.assign((frame: HTMLIFrameElement) => ({
    bind(event: string, cb: () => void) { if ((error || ready) && event === (error ? "error" : "ready")) queueMicrotask(cb); }, unbind: () => { if (checkDetached && !frame.isConnected) throw new Error("detached postMessage"); }, pause: vi.fn(),
    getDuration(cb: (n: number) => void) { cb(duration); }, getCurrentSound(cb: (s: SoundCloudPreviewSound) => void) { cb({ title: "Track", ...sound }); },
  }), { Events: { READY: "ready", ERROR: "error" } });
  const loadApi: LoadSoundCloudPreviewApi = async () => { if (offline) throw new Error("offline"); return { Widget }; };
  const view = render(<SoundCloudTab resolve={resolve} loadApi={loadApi} pending={false} problem={problem} onAdd={add} clearProblem={vi.fn()} />);
  const input = screen.getByRole("textbox");
  fireEvent.change(input, { target: { value: "https://soundcloud.com/artist/track" } });
  return { add, input, unmount: view.unmount };
}
describe("SoundCloud add preview", () => {
  it("unbinds the real SDK before its iframe is detached on dialog close", async () => {
    const { unmount } = setup({ checkDetached: true });
    await screen.findByText("Track");
    expect(() => unmount()).not.toThrow();
  });
  it("reports widget rejection as an unaddable link", async () => {
    setup({ error: true });
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.soundcloud.invalid"));
  });
  it("reports an API transport failure with retry copy", async () => {
    setup({ offline: true });
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.soundcloud.previewFailed"));
  });
  it("measures a public track and posts only after preview", async () => {
    const { add } = setup();
    await screen.findByText("Track");
    fireEvent.click(screen.getByRole("button"));
    expect(add).toHaveBeenCalledWith({ source: "SOUNDCLOUD", url: "https://soundcloud.com/artist/track", durationMs: 120000 });
  });
  it.each([{ policy: "SNIP" }, { duration: 30000, full_duration: 120000 }])("rejects snippets %o", async (sound) => {
    const { add, input } = setup({ sound });
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.soundcloud.snippetRejected"));
    expect(input.getAttribute("aria-invalid")).toBe("true");
    fireEvent.click(screen.getByRole("button")); expect(add).not.toHaveBeenCalled();
  });
  it.each([999, 1200001, NaN])("rejects invalid duration %s", async (duration) => {
    setup({ duration }); expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.badDuration"));
    expect((screen.getByRole("button") as HTMLButtonElement).disabled).toBe(true);
  });
  it.each([25, 1000])("accepts encoding duration difference %s ms (R22)", async (difference) => {
    setup({ sound: { duration: 120000, full_duration: 120000 + difference } });
    await waitFor(() => expect((screen.getByRole("button") as HTMLButtonElement).disabled).toBe(false));
  });
  it.each([1000, 1200000])("accepts inclusive duration bound %s", async (duration) => {
    setup({ duration }); await waitFor(() => expect((screen.getByRole("button") as HTMLButtonElement).disabled).toBe(false));
  });
  it("keeps server error copy in an associated alert", async () => {
    const { input } = setup({ problem: "playback.error.generic" });
    await screen.findByText("Track");
    const error = screen.getByRole("alert");
    expect(error.textContent).toBe(t("playback.error.generic"));
    expect(input.getAttribute("aria-describedby")).toContain(error.id);
  });
});

const slugPrefix = "https://soundcloud.com/artist/";
it.each([
  { edit: "append at the caret", value: slugPrefix, start: slugPrefix.length, end: slugPrefix.length },
  { edit: "replace the selected slug", value: `${slugPrefix}old`, start: slugPrefix.length, end: slugPrefix.length + 3 },
])("lets the browser $edit on fragment paste", ({ value, start, end }) => {
  const { input } = setup();
  fireEvent.change(input, { target: { value } });
  expect(fireEvent.paste(input, { clipboardData: { getData: () => "track" } })).toBe(true);
  expect(input).toHaveProperty("value", value);
  // jsdom has no native paste editing; browser coverage exercises the actual caret and selected range.
  fireEvent.change(input, { target: { value: value.slice(0, start) + "track" + value.slice(end) } });
  expect(input).toHaveProperty("value", `${slugPrefix}track`);
});

it("resolves a short link before creating a widget and submits the canonical URL", async () => {
  const canonical = "https://soundcloud.com/resolved/song";
  let finish!: (value: { url: string; title: string; artworkUrl: null }) => void;
  const resolve = vi.fn(() => new Promise<{ url: string; title: string; artworkUrl: null }>(r => { finish = r; }));
  const { input, add } = setup({ resolve });
  fireEvent.change(input, { target: { value: "https://on.soundcloud.com/short" } });
  expect(document.querySelector("iframe")).toBeNull();
  expect(screen.getByRole("button")).toHaveProperty("disabled", true);
  finish({ url: canonical, title: "Track", artworkUrl: null });
  await screen.findByText("Track");
  expect(new URL(document.querySelector("iframe")!.src).searchParams.get("url")).toBe(canonical);
  fireEvent.click(screen.getByRole("button"));
  expect(add).toHaveBeenCalledWith({ source: "SOUNDCLOUD", url: canonical, durationMs: 120000 });
});

it.each([
  [new ApiError(429, "COM-429"), "playback.error.tooMany"],
  [new ApiError(400, "PLY-014"), "playback.soundcloud.invalid"],
  [new ApiError(503, "PLY-015"), "playback.soundcloud.previewFailed"],
  [new TypeError("network"), "playback.soundcloud.previewFailed"],
] as const)("maps resolve failure %s to existing copy", async (error, key) => {
  setup({ resolve: async () => { throw error; } });
  expect((await screen.findByRole("alert")).textContent).toBe(t(key));
  expect(document.querySelector("iframe")).toBeNull();
  expect(screen.getByRole("button")).toHaveProperty("disabled", true);
});

it("ignores late success and failure after input changes, including an API that ignores abort", async () => {
  const pending: { input: string; done: (v: { url: string; title: string; artworkUrl: null }) => void; fail: (e: Error) => void }[] = [];
  const resolve = (input: string) => new Promise<{ url: string; title: string; artworkUrl: null }>((done, fail) => pending.push({ input, done, fail }));
  const { input, add } = setup({ resolve });
  fireEvent.change(input, { target: { value: "https://on.soundcloud.com/second" } });
  fireEvent.change(input, { target: { value: "https://on.soundcloud.com/third" } });
  pending[2]!.done({ url: "https://soundcloud.com/new/song", title: "Track", artworkUrl: null });
  await screen.findByText("Track");
  pending[0]!.done({ url: "https://soundcloud.com/old/song", title: "Old", artworkUrl: null });
  pending[1]!.fail(new ApiError(400, "PLY-014"));
  await waitFor(() => expect(new URL(document.querySelector("iframe")!.src).searchParams.get("url")).toBe("https://soundcloud.com/new/song"));
  expect(screen.queryByRole("alert")).toBeNull();
  fireEvent.click(screen.getByRole("button"));
  expect(add).toHaveBeenCalledWith({ source: "SOUNDCLOUD", url: "https://soundcloud.com/new/song", durationMs: 120000 });
});

it("uses a Loft card with widget metadata and attribution while the measuring engine stays hidden", async () => {
  setup({ sound: { title: "Widget track", user: { username: "Widget artist" }, artwork_url: "https://i1.sndcdn.com/art.jpg" } });
  await screen.findByText("Widget artist"); expect(screen.getByText("Widget track")).toBeTruthy();
  const link = screen.getByRole("link", { name: t("playback.soundcloud.listen") });
  expect(link.getAttribute("href")).toBe("https://soundcloud.com/artist/track"); expect(link.querySelector("svg")).toBeTruthy();
  expect(document.querySelector("img")?.getAttribute("src")).toBe("https://i1.sndcdn.com/art.jpg");
  const frame = document.querySelector("iframe")!;
  expect(frame.getAttribute("aria-hidden")).toBe("true"); expect(frame.tabIndex).toBe(-1);
  expect(frame.style.pointerEvents).toBe("none"); expect(frame.style.opacity).toBe("0");
  expect(frame.style.display).not.toBe("none");
});

it("shows measuring without an error through 19.9 s, then fails at 20 s", async () => {
  vi.useFakeTimers();
  setup({ ready: false });
  // Resolve the server request and commit the preview before starting its clock.
  await act(() => vi.advanceTimersByTimeAsync(0));
  await act(() => vi.advanceTimersByTimeAsync(19900));
  expect(screen.getByRole("status").textContent).toBe(t("playback.add.measuring"));
  expect(screen.queryByRole("alert")).toBeNull();
  expect(screen.getByRole("button")).toHaveProperty("disabled", true);
  await act(() => vi.advanceTimersByTimeAsync(100));
  expect(screen.queryByRole("status")).toBeNull();
  expect(screen.getByRole("alert").textContent).toBe(t("playback.soundcloud.previewFailed"));
});
