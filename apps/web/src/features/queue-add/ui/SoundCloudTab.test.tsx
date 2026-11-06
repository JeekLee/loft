// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import type { LoadSoundCloudPreviewApi, SoundCloudPreviewSound } from "../model/soundcloud-preview";
import { SoundCloudTab } from "./SoundCloudTab";

afterEach(cleanup);
function setup({ duration = 120000, sound = {}, problem = null, error = false, offline = false, checkDetached = false }: { checkDetached?: boolean; error?: boolean; offline?: boolean; duration?: number; sound?: SoundCloudPreviewSound; problem?: "playback.error.generic" | null } = {}) {
  const add = vi.fn();
  const Widget = Object.assign((frame: HTMLIFrameElement) => ({
    bind(event: string, cb: () => void) { if (event === (error ? "error" : "ready")) queueMicrotask(cb); }, unbind: () => { if (checkDetached && !frame.isConnected) throw new Error("detached postMessage"); }, pause: vi.fn(),
    getDuration(cb: (n: number) => void) { cb(duration); }, getCurrentSound(cb: (s: SoundCloudPreviewSound) => void) { cb({ title: "Track", ...sound }); },
  }), { Events: { READY: "ready", ERROR: "error" } });
  const loadApi: LoadSoundCloudPreviewApi = async () => { if (offline) throw new Error("offline"); return { Widget }; };
  const view = render(<SoundCloudTab loadApi={loadApi} pending={false} problem={problem} onAdd={add} clearProblem={vi.fn()} />);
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
