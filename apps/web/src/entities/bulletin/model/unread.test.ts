import { expect, it } from "vitest";
import { boardUnreadStore, setBoardUnread, boardDots } from "./unread";
it("one boolean controls sprite and prompt dots only on a board map/target", () => {
  setBoardUnread(true);
  expect(boardUnreadStore.getState().boardUnread).toBe(true);
  expect(boardDots(true, true, "board")).toEqual({ sprite: true, prompt: true });
  expect(boardDots(true, true, "seat")).toEqual({ sprite: true, prompt: false });
  expect(boardDots(true, false, "computer")).toEqual({ sprite: false, prompt: false });
  setBoardUnread(false);
  expect(boardDots(boardUnreadStore.getState().boardUnread, true, "board")).toEqual({ sprite: false, prompt: false });
});
