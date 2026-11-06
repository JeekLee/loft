// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { ClientMessage } from "@loft/protocol";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { clearToasts, Toaster } from "@/shared/ui/toast";
import { t } from "@/shared/lib/i18n";

import { BubbleInput } from "./BubbleInput";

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
      <BubbleInput /><Toaster />
    </WorldProvider>,
  );
  const chats = () => sent.filter((s) => s.body.case === "sendChat").map((s) => (s.body.value as { text: string }).text);
  return { world, chats, sent, receive: world.receive };
}

function setupWithSent() {
  const ctx = setup();
  return { ...ctx, sent: ctx.sent };
}

const input = () => screen.queryByRole("textbox", { name: t("world.bubble.label") });

describe("BubbleInput", () => {
  it("opens with Enter on the page and with the button (touch), focused", () => {
    setup();
    expect(input()).toBeNull();

    fireEvent.keyDown(document.body, { key: "Enter" });
    expect(document.activeElement).toBe(input());

    fireEvent.keyDown(input()!, { key: "Escape" });
    expect(input()).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: t("world.bubble.open") }));
    expect(document.activeElement).toBe(input());
  });

  it("does not open under a modal dialog, even when Enter lands on <body> (I1)", () => {
    setup();
    const dialog = document.createElement("div");
    dialog.setAttribute("aria-modal", "true");
    document.body.appendChild(dialog);
    fireEvent.keyDown(document.body, { key: "Enter" });
    expect(input()).toBeNull();
    dialog.remove();
  });

  it("gives the focus back to the open button after Escape (M6)", () => {
    setup();
    fireEvent.keyDown(document.body, { key: "Enter" });
    fireEvent.keyDown(input()!, { key: "Escape" });
    expect(document.activeElement).toBe(screen.getByRole("button", { name: t("world.bubble.open") }));
  });

  it("says so offline and does not spend the rate limit (M7)", () => {
    const { world, sent } = setupWithSent();
    world.disconnected();
    fireEvent.keyDown(document.body, { key: "Enter" });
    const say = (text: string) => {
      fireEvent.change(input()!, { target: { value: text } });
      fireEvent.keyDown(input()!, { key: "Enter" });
    };
    say("하나");
    say("하나");
    say("하나");
    expect(screen.getByRole("status").textContent).toContain(t("world.offline"));

    // Back online: the offline attempts did not use up the 2/s budget.
    world.connected((message) => sent.push(message));
    say("둘");
    fireEvent.keyDown(document.body, { key: "Enter" });
    say("셋");
    expect(sent.filter((s) => s.body.case === "sendChat")).toHaveLength(2);
  });

  it("does not steal Enter from buttons or other inputs", () => {
    setup();
    const other = document.createElement("button");
    document.body.appendChild(other);
    fireEvent.keyDown(other, { key: "Enter" });
    expect(input()).toBeNull();
    other.remove();
  });

  it("sends with Enter and closes; the bubble shows only when the server echoes it", () => {
    const { chats, world, receive } = setup();
    fireEvent.keyDown(document.body, { key: "Enter" });

    fireEvent.change(input()!, { target: { value: "안녕하세요" } });
    fireEvent.keyDown(input()!, { key: "Enter" });

    expect(chats()).toEqual(["안녕하세요"]);
    expect(input()).toBeNull();
    expect(world.store.getState().bubbles.u1).toBeUndefined();
    act(() => receive(m.chat({ seq: 2 }, "u1", "안녕하세요")));
    expect(world.store.getState().bubbles.u1?.text).toBe("안녕하세요");
  });

  it("ignores Enter while an IME composition is in progress (Korean input)", () => {
    const { chats } = setup();
    fireEvent.keyDown(document.body, { key: "Enter" });
    fireEvent.change(input()!, { target: { value: "안녕" } });

    fireEvent.keyDown(input()!, { key: "Enter", isComposing: true });

    expect(chats()).toEqual([]);
    expect(input()).not.toBeNull();
  });

  it("caps the text at 80 characters and shows a counter", () => {
    setup();
    fireEvent.keyDown(document.body, { key: "Enter" });

    fireEvent.change(input()!, { target: { value: "가".repeat(85) } });

    expect((input() as HTMLInputElement).value).toBe("가".repeat(80));
    expect(screen.getByText(t("world.bubble.counter", { count: 80, max: 80 }))).toBeTruthy();
  });

  it("holds back a third message within a second (soft limit 2/s) and keeps the text", () => {
    const { chats } = setup();
    const say = (text: string) => {
      fireEvent.keyDown(document.body, { key: "Enter" });
      fireEvent.change(input()!, { target: { value: text } });
      fireEvent.keyDown(input()!, { key: "Enter" });
    };

    say("하나");
    say("둘");
    say("셋");

    expect(chats()).toEqual(["하나", "둘"]);
    expect((input() as HTMLInputElement).value).toBe("셋");
    expect(screen.getByRole("status").textContent).toContain(t("world.bubble.tooFast"));

    act(() => vi.advanceTimersByTime(1000));
    fireEvent.keyDown(input()!, { key: "Enter" });
    expect(chats()).toEqual(["하나", "둘", "셋"]);
  });

  it("closes without sending on an empty Enter", () => {
    const { chats } = setup();
    fireEvent.keyDown(document.body, { key: "Enter" });
    fireEvent.keyDown(input()!, { key: "Enter" });
    expect(chats()).toEqual([]);
    expect(input()).toBeNull();
  });

  it("closes without sending on a whitespace-only Enter, and opens empty next time (M2b U2: Enter toggles)", () => {
    const { chats } = setup();
    fireEvent.keyDown(document.body, { key: "Enter" });
    fireEvent.change(input()!, { target: { value: "   " } });
    fireEvent.keyDown(input()!, { key: "Enter" });
    expect(chats()).toEqual([]);
    expect(input()).toBeNull();
    fireEvent.keyDown(document.body, { key: "Enter" });
    expect(input()).toHaveProperty("value", "");
  });
});
