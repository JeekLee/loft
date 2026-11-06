// @vitest-environment jsdom
import { type ClientMessage, EmoteKind } from "@loft/protocol";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { clearToasts, Toaster } from "@/shared/ui/toast";
import { t } from "@/shared/lib/i18n";

import { EmoteBar } from "./EmoteBar";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(10_000);
});
afterEach(() => {
  cleanup();
  clearToasts();
  vi.useRealTimers();
});

function setup() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => Date.now() });
  world.connected((message) => sent.push(message));
  world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] }));
  render(
    <WorldProvider world={world}>
      <EmoteBar /><Toaster />
    </WorldProvider>,
  );
  return () => sent.filter((s) => s.body.case === "sendEmote").map((s) => (s.body.value as { kind: EmoteKind }).kind);
}

describe("EmoteBar", () => {
  it("has the six emotes in order, each a labelled button", () => {
    setup();
    const bar = screen.getByRole("toolbar", { name: t("world.emote.bar") });
    const buttons = [...bar.querySelectorAll("button")];
    expect(buttons.map((b) => b.textContent)).toEqual(["👍", "😂", "😮", "❤️", "👏", "🎵"]);
    expect(buttons[3]?.getAttribute("aria-label")).toBe(t("world.emote.heart"));
  });

  it("sends the emote on click", () => {
    const sentKinds = setup();
    fireEvent.click(screen.getByRole("button", { name: t("world.emote.clap") }));
    expect(sentKinds()).toEqual([EmoteKind.CLAP]);
  });

  it("holds back a fourth emote within a second (soft limit 3/s) and says so", () => {
    const sentKinds = setup();
    const heart = screen.getByRole("button", { name: t("world.emote.heart") });
    for (let i = 0; i < 4; i += 1) fireEvent.click(heart);

    expect(sentKinds()).toHaveLength(3);
    expect(screen.getByRole("status").textContent).toContain(t("world.emote.tooFast"));

    act(() => vi.advanceTimersByTime(1000));
    fireEvent.click(heart);
    expect(sentKinds()).toHaveLength(4);
    act(() => vi.advanceTimersByTime(1800));
    expect(screen.getByRole("status").textContent).toBe("");
  });
});
