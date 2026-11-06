// @vitest-environment jsdom
import { expect, it } from "vitest";
import { createDoorIntroDisclosure } from "./door-intro-disclosure";

it("reveals actual full text on focus and tap for intro-only doors, and dismisses on Escape/blur", () => {
  const parent = document.createElement("div");
  document.body.append(parent);
  const disclosure = createDoorIntroDisclosure(parent);
  const full = "긴 작업실 소개 ".repeat(8);
  disclosure.update(full, "소개 전문 보기");
  expect(disclosure.detail.hidden).toBe(true);
  disclosure.button.focus();
  expect(disclosure.detail.hidden).toBe(false);
  expect(disclosure.detail.textContent).toBe(full);
  expect(disclosure.button.getAttribute("aria-expanded")).toBe("true");
  disclosure.button.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
  expect(disclosure.detail.hidden).toBe(true);
  disclosure.button.click();
  expect(disclosure.detail.hidden).toBe(false);
  disclosure.button.blur();
  expect(disclosure.detail.hidden).toBe(true);
  disclosure.update("", "소개 전문 보기");
  expect(disclosure.button.hidden).toBe(true);
  disclosure.destroy();
  expect(parent.children).toHaveLength(0);
  parent.remove();
});
