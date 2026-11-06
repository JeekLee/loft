import { expect, it } from "vitest";

import { normalizeNoticeBody, normalizeNoticeTitle, noticeLength, validNoticeText } from "./index";

it("matches Java strip, preserves nonbreaking spaces, normalizes body newlines", () => {
  expect(normalizeNoticeTitle("\u001c\u3000한😀\u2003\n")).toBe("한😀");
  expect(normalizeNoticeTitle("\u00a0한\u00a0")).toBe("\u00a0한\u00a0");
  expect(normalizeNoticeTitle("\ufeff한\ufeff")).toBe("\ufeff한\ufeff");
  expect(normalizeNoticeBody(" \r\n한😀\r둘\r\n끝 \n")).toBe("한😀\n둘\n끝");
  expect(noticeLength("한😀")).toBe(2);
  expect(validNoticeText("😀".repeat(2000), 2000)).toBe(true);
  expect(validNoticeText("😀".repeat(2001), 2000)).toBe(false);
  expect(validNoticeText("😀".repeat(60), 60)).toBe(true);
  expect(validNoticeText("😀".repeat(61), 60)).toBe(false);
});
