import { expect, it } from "vitest";
import { micTipPosition } from "./mic-tip-placement";

it.each([
  { width: 412, height: 915, mic: { left: 181, top: 841 }, sheet: { top: 715 } },
  { width: 915, height: 412, mic: { left: 432.5, top: 342 }, sheet: { top: 216 } },
])("clears both the collapsed sheet bar and mic at $width × $height", ({ width, height, mic, sheet }) => {
  const position = micTipPosition(width, height, mic, sheet);
  const rect = { left: position.left, top: height - position.bottom - 110, bottom: height - position.bottom, right: position.left + 320 };
  expect(rect.left).toBeGreaterThanOrEqual(0);
  expect(rect.right).toBeLessThanOrEqual(width);
  expect(rect.top).toBeGreaterThanOrEqual(0);
  expect(rect.bottom + 12).toBeLessThanOrEqual(sheet.top);
  expect(rect.bottom + 12).toBeLessThanOrEqual(mic.top);
});

it("keeps desktop tips above the mic without a phone sheet", () => {
  expect(micTipPosition(1280, 800, { left: 1200, top: 700 })).toEqual({ left: 944, bottom: 112 });
});
