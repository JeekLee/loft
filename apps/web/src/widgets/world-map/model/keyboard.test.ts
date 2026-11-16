// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";

import { createKeyboard } from "./keyboard";

afterEach(() => {
  document.body.innerHTML = "";
});

const key = (type: "keydown" | "keyup", code: string, target: EventTarget = document.body, repeat = false) => {
  const event = new KeyboardEvent(type, { code, key: code, bubbles: true, cancelable: true, repeat });
  target.dispatchEvent(event);
  return event;
};

describe("keyboard input", () => {
  it("maps WASD and arrows to a direction, diagonals included", () => {
    const keyboard = createKeyboard(window, { onInteract: () => {} });
    key("keydown", "KeyD");
    key("keydown", "ArrowUp");
    expect(keyboard.direction()).toEqual({ dx: 1, dy: -1 });
    key("keyup", "KeyD");
    expect(keyboard.direction()).toEqual({ dx: 0, dy: -1 });
    key("keydown", "ArrowDown");
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    keyboard.dispose();
  });

  it("keeps arrows from scrolling the page", () => {
    const keyboard = createKeyboard(window, { onInteract: () => {} });
    expect(key("keydown", "ArrowLeft").defaultPrevented).toBe(true);
    keyboard.dispose();
  });

  it("E interacts once per press", () => {
    const onInteract = vi.fn();
    const keyboard = createKeyboard(window, { onInteract });
    key("keydown", "KeyE");
    key("keydown", "KeyE", document.body, true);
    expect(onInteract).toHaveBeenCalledTimes(1);
    keyboard.dispose();
  });

  it("ignores typing in inputs and everything while a modal dialog is open", () => {
    const onInteract = vi.fn();
    const keyboard = createKeyboard(window, { onInteract });
    const input = document.createElement("input");
    document.body.append(input);
    key("keydown", "KeyW", input);
    key("keydown", "KeyE", input);
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    expect(onInteract).not.toHaveBeenCalled();

    key("keydown", "KeyW");
    const dialog = document.createElement("div");
    dialog.setAttribute("aria-modal", "true");
    document.body.append(dialog);
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    key("keydown", "KeyE");
    expect(onInteract).not.toHaveBeenCalled();
    keyboard.dispose();
  });

  it("releases every key when the window loses focus and stops listening after dispose", () => {
    const keyboard = createKeyboard(window, { onInteract: () => {} });
    key("keydown", "KeyA");
    window.dispatchEvent(new Event("blur"));
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    keyboard.dispose();
    key("keydown", "KeyA");
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
  });
});

it("does not reopen a window when E was consumed by its close shortcut", () => {
  const close = (event: KeyboardEvent) => event.preventDefault();
  window.addEventListener("keydown", close);
  const onInteract = vi.fn();
  const keyboard = createKeyboard(window, { onInteract });
  key("keydown", "KeyE");
  expect(onInteract).not.toHaveBeenCalled();
  keyboard.dispose();
  window.removeEventListener("keydown", close);
});

describe("M22 R23: writing a message never reaches the map", () => {
  it("WASD, arrows, E and Enter typed into a textarea never move or interact, even without a modal", () => {
    const onInteract = vi.fn();
    const keyboard = createKeyboard(window, { onInteract });
    const textarea = document.createElement("textarea");
    document.body.append(textarea);
    for (const code of ["KeyW", "KeyA", "KeyS", "KeyD", "ArrowUp", "ArrowLeft", "KeyE", "Enter"]) {
      expect(key("keydown", code, textarea).defaultPrevented).toBe(false);
    }
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    expect(onInteract).not.toHaveBeenCalled();
    keyboard.dispose();
  });

  it("a held key stops counting once the 쪽지함 (an aria-modal dialog) is open", () => {
    const keyboard = createKeyboard(window, { onInteract: () => {} });
    key("keydown", "KeyD");
    const dialog = document.createElement("div");
    dialog.setAttribute("aria-modal", "true");
    document.body.append(dialog);
    expect(keyboard.direction()).toEqual({ dx: 0, dy: 0 });
    keyboard.dispose();
  });
});
