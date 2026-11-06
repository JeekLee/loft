import { expect, it } from "vitest";
import { boardUnreadStore, setBoardUnread } from "./unread";
it("stores the unread state shared by the feed and board badge", () => {
  setBoardUnread(true);
  expect(boardUnreadStore.getState().boardUnread).toBe(true);
  setBoardUnread(false);
  expect(boardUnreadStore.getState().boardUnread).toBe(false);
});
