// @vitest-environment jsdom
import { create, PerformStateSchema } from "@loft/protocol";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { createPerform, PerformProvider } from "@/entities/perform";
import { type Voice, VoiceProvider, type VoiceState } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { t } from "@/shared/lib/i18n";

import { TalkbackButton } from "./TalkbackButton";

const TYPING = "typing";
const flag = vi.hoisted(() => ({ perform: true }));
vi.mock("@/shared/config/features", () => ({ features: flag }));
afterEach(() => {
  cleanup();
  flag.perform = true;
});
function setup(on = false) {
  const perform = createPerform();
  perform.setScope("room");
  perform.setPlaying("song");
  const stage = create(PerformStateSchema, {
    studioId: "room",
    itemId: "song",
    performerUserId: "other",
    version: 1n,
    talkbackEnabled: true,
  });
  perform.receive(stage);
  const hold = vi.fn();
  perform.attach(hold, () => {});
  const world = createWorld({ now: () => 0 });
  world.store.setState({ selfUserId: "me" });
  const store = createStore<VoiceState>()(() => ({ mic: on ? "on" : "off" }) as VoiceState);
  const enableMic = vi.fn(async () => {
    store.setState({ mic: "on" });
    return "on" as const;
  });
  const disableMic = vi.fn(async () => {
    store.setState({ mic: "off" });
  });
  const voice = { store, enableMic, disableMic } as unknown as Voice;
  const view = render(
    <WorldProvider world={world}>
      <VoiceProvider voice={voice}>
        <PerformProvider perform={perform}>
          <TalkbackButton />
          <input aria-label={TYPING} />
        </PerformProvider>
      </VoiceProvider>
    </WorldProvider>,
  );
  return { ...view, perform, world, stage, store, hold, enableMic, disableMic };
}

describe("talkback hold UI", () => {
  it.each(["blur", "pointercancel", "pointerup", "visibilitychange", "unmount"])(
    "releases and restores mic on %s",
    async (event) => {
      const s = setup();
      fireEvent.pointerDown(screen.getByRole("button"), { button: 0 });
      await waitFor(() => expect(s.enableMic).toHaveBeenCalledTimes(1));
      expect(s.hold).toHaveBeenCalledWith(true);
      if (event === "unmount") s.unmount();
      else if (event === "visibilitychange") {
        Object.defineProperty(document, "visibilityState", {
          configurable: true,
          value: "hidden",
        });
        fireEvent(document, new Event("visibilitychange"));
        Object.defineProperty(document, "visibilityState", {
          configurable: true,
          value: "visible",
        });
      } else fireEvent(window, new Event(event));
      await waitFor(() => expect(s.disableMic).toHaveBeenCalledTimes(1));
      expect(s.hold.mock.calls).toEqual([[true], [false]]);
    },
  );
  it("supports T outside typing, releases even if focus moves to an input, and preserves a previously on mic", async () => {
    const s = setup(true);
    fireEvent.keyDown(screen.getByRole("textbox"), { code: "KeyT" });
    expect(s.hold).not.toHaveBeenCalled();
    fireEvent.keyDown(window, { code: "KeyT" });
    fireEvent.keyDown(window, { code: "KeyT", repeat: true });
    fireEvent.keyUp(screen.getByRole("textbox"), { code: "KeyT" });
    await act(async () => {});
    expect(s.hold.mock.calls).toEqual([[true], [false]]);
    expect(s.disableMic).not.toHaveBeenCalled();
  });
  it("releases when disabled by the performer and exposes the disabled tooltip", async () => {
    const s = setup();
    fireEvent.keyDown(window, { code: "KeyT" });
    act(() => s.perform.receive({ ...s.stage, version: 2n, talkbackEnabled: false }));
    await waitFor(() => expect(s.hold).toHaveBeenLastCalledWith(false));
    expect(screen.getByRole("button").title).toBe(t("perform.talkback.disabled"));
    fireEvent.keyDown(window, { code: "KeyT" });
    expect(s.hold.mock.calls).toHaveLength(2);
  });
  it("hides for performer, empty state and flag off", () => {
    const s = setup();
    act(() => s.world.store.setState({ selfUserId: "other" }));
    expect(screen.queryByRole("button")).toBeNull();
    act(() => s.world.store.setState({ selfUserId: "me" }));
    act(() => s.perform.receive({ ...s.stage, version: 2n, itemId: "" }));
    expect(screen.queryByRole("button")).toBeNull();
    flag.perform = false;
    act(() => s.perform.receive({ ...s.stage, version: 3n }));
    expect(screen.queryByRole("button")).toBeNull();
  });
});
