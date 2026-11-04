// @vitest-environment jsdom
import { afterEach, describe, expect, it } from "vitest";

import { isMicShortcut, micButtonView } from "./mic-button";

describe("micButtonView", () => {
  it.each([
    ["connected", "off", "off", "off", false, false, false],
    ["connected", "on", "on", "on", true, false, false],
    ["connected", "on", "speaking", "speaking", true, false, false],
    ["connected", "pending", "off", "pending", true, false, false],
    ["connected", "denied", "off", "denied", false, false, true],
    ["connected", "unavailable", "off", "unavailable", false, true, true],
    ["connected", "error", "off", "off", false, false, false],
    ["connecting", "off", "off", "connecting", false, true, false],
    ["reconnecting", "on", "on", "connecting", false, true, false],
    ["off", "off", "off", "connecting", false, true, false],
    ["unavailable", "off", "off", "voiceUnavailable", false, true, true],
    ["replaced", "off", "off", "voiceUnavailable", false, true, true],
    ["reconnecting", "denied", "off", "denied", false, false, true],
  ] as const)("%s + mic %s + me %s → %s", (status, mic, self, kind, pressed, inert, crossed) => {
    const view = micButtonView(status, mic, self);
    expect(view).toEqual({ kind, pressed, inert, crossed, hintKey: `voice.mic.state.${kind}` });
  });
});

describe("isMicShortcut", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  const press = (target: EventTarget, init: KeyboardEventInit = {}) => {
    let result: boolean | null = null;
    const listener = (event: Event) => (result = isMicShortcut(event as KeyboardEvent, document));
    window.addEventListener("keydown", listener);
    target.dispatchEvent(new KeyboardEvent("keydown", { code: "KeyM", bubbles: true, ...init }));
    window.removeEventListener("keydown", listener);
    return result;
  };

  it("M on the page toggles; by code, so a Korean layout (ㅡ) works too", () => {
    expect(press(document.body)).toBe(true);
    expect(press(document.body, { key: "ㅡ" })).toBe(true);
  });

  it("not while typing, with modifiers, on repeat or under a modal", () => {
    const input = document.body.appendChild(document.createElement("input"));
    expect(press(input)).toBe(false);
    const area = document.body.appendChild(document.createElement("textarea"));
    expect(press(area)).toBe(false);
    expect(press(document.body, { ctrlKey: true })).toBe(false);
    expect(press(document.body, { shiftKey: true })).toBe(false);
    expect(press(document.body, { repeat: true })).toBe(false);
    expect(press(document.body, { code: "KeyN" })).toBe(false);
    const select = document.body.appendChild(document.createElement("select"));
    expect(press(select)).toBe(false);
    const editable = document.body.appendChild(document.createElement("div"));
    editable.setAttribute("contenteditable", "true");
    const inner = editable.appendChild(document.createElement("span"));
    expect(press(inner)).toBe(false);
    const menu = document.body.appendChild(document.createElement("ul"));
    menu.setAttribute("role", "menu");
    const menuItem = menu.appendChild(document.createElement("button"));
    expect(press(menuItem)).toBe(false);
    expect(press(document.body)).toBe(true);
    const dialog = document.body.appendChild(document.createElement("div"));
    dialog.setAttribute("aria-modal", "true");
    expect(press(document.body)).toBe(false);
  });
});
