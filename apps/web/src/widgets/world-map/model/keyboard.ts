import type { KeyDirection } from "./locomotion";

const DIRECTIONS: Record<string, KeyDirection> = {
  KeyW: { dx: 0, dy: -1 },
  ArrowUp: { dx: 0, dy: -1 },
  KeyS: { dx: 0, dy: 1 },
  ArrowDown: { dx: 0, dy: 1 },
  KeyA: { dx: -1, dy: 0 },
  ArrowLeft: { dx: -1, dy: 0 },
  KeyD: { dx: 1, dy: 0 },
  ArrowRight: { dx: 1, dy: 0 },
};
const INTERACT = "KeyE";

export type Keyboard = {
  /** Sum of the held direction keys (each axis −1, 0 or 1); zero while a modal dialog is open. */
  direction(): KeyDirection;
  reset(): void;
  dispose(): void;
};

const isEditable = (target: EventTarget | null) => {
  if (!(target instanceof HTMLElement)) return false;
  return target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName) || target.closest("[contenteditable='true']") !== null;
};

const modalOpen = (doc: Document) => doc.querySelector("[aria-modal='true']") !== null;

/**
 * WASD / arrows to walk, E to interact (by `event.code`, so it works with a Korean keyboard layout). Keys
 * typed into a field (bubble input) or pressed under a modal dialog (elevator) never move the avatar.
 */
export function createKeyboard(target: Window, handlers: { onInteract: () => void }): Keyboard {
  const doc = target.document;
  const held = new Set<string>();

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.defaultPrevented || event.isComposing || event.altKey || event.ctrlKey || event.metaKey) return;
    if (isEditable(event.target) || modalOpen(doc)) return;
    if (event.code in DIRECTIONS) {
      held.add(event.code);
      event.preventDefault();
    } else if (event.code === INTERACT && !event.repeat) {
      handlers.onInteract();
    }
  };
  const onKeyUp = (event: KeyboardEvent) => {
    held.delete(event.code);
  };
  const onBlur = () => held.clear();

  target.addEventListener("keydown", onKeyDown);
  target.addEventListener("keyup", onKeyUp);
  target.addEventListener("blur", onBlur);

  return {
    reset() { held.clear(); },
    direction() {
      if (modalOpen(doc)) return { dx: 0, dy: 0 };
      let dx = 0;
      let dy = 0;
      for (const code of held) {
        const d = DIRECTIONS[code]!;
        dx += d.dx;
        dy += d.dy;
      }
      return { dx: Math.sign(dx), dy: Math.sign(dy) };
    },
    dispose() {
      held.clear();
      target.removeEventListener("keydown", onKeyDown);
      target.removeEventListener("keyup", onKeyUp);
      target.removeEventListener("blur", onBlur);
    },
  };
}
