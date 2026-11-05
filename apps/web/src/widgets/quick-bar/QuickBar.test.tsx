// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { t } from "@/shared/lib/i18n";
import { QuickBar } from "./index";

const open = vi.hoisted(() => vi.fn());
vi.mock("@/features/game-shell", () => ({ openInventory: open }));
vi.mock("@/features/emote-bar", () => ({ EmoteBar: () => <button>{t("world.emote.bar")}</button> }));
vi.mock("@/features/mic-toggle", () => ({ MicButton: () => <button>{t("voice.mic.label")}</button> }));
vi.mock("@/features/bubble-input", () => ({ BubbleInput: () => <button>{t("world.bubble.open")}</button> }));
vi.mock("@/features/talkback", () => ({ TalkbackButton: () => null }));
afterEach(cleanup);
it("opens inventory with the bag and supports arrow/Home/End toolbar navigation", () => {
  render(<QuickBar />);
  expect(screen.getByRole("button", { name: t("world.emote.bar") })).toBeTruthy();
  expect(document.querySelector(".phone-emote-control")).toBeNull();
  const bag = screen.getByRole("button", { name: t("inventory.title") });
  fireEvent.click(bag);
  expect(open).toHaveBeenCalledTimes(1);
  bag.focus();
  const worldKey = vi.fn();
  window.addEventListener("keydown", worldKey);
  fireEvent.keyDown(bag, { key: "Home" });
  expect(document.activeElement).toBe(screen.getByRole("button", { name: t("voice.mic.label") }));
  fireEvent.keyDown(document.activeElement!, { key: "End" });
  expect(document.activeElement).toBe(bag);
  fireEvent.keyDown(bag, { key: "ArrowRight" });
  expect(document.activeElement).toBe(screen.getByRole("button", { name: t("voice.mic.label") }));
  expect(worldKey).not.toHaveBeenCalled();
  window.removeEventListener("keydown", worldKey);
  expect(screen.getByRole("button", { name: t("world.bubble.open") }).closest("[role='toolbar']")).toBeNull();
});
it("hides the phone quick row while the bubble input has focus", () => {
  vi.stubGlobal("matchMedia", (q: string) => ({ matches: q.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  render(<QuickBar />);
  const root = document.querySelector(".quick-bar")!;
  const input = document.createElement("input");
  input.setAttribute("aria-label", t("world.bubble.label"));
  root.append(input);
  fireEvent.focusIn(input);
  expect(document.querySelector(".quick-bar-row")?.hasAttribute("hidden")).toBe(true);
  fireEvent.blur(input);
  expect(document.querySelector(".quick-bar-row")?.hasAttribute("hidden")).toBe(false);
  vi.unstubAllGlobals();
});
