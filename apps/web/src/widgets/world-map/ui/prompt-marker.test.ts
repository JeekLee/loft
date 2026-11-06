// @vitest-environment jsdom
import { expect, it } from "vitest";
import { createPromptMarker } from "./prompt-marker";
it("provides a readable quest glyph and contextual accessible name, hidden until needed", () => {
  const parent = document.createElement("div");
  const marker = createPromptMarker(parent, "새 공지");
  expect(marker.textContent).toBe("!");
  expect(marker.getAttribute("aria-label")).toBe("새 공지");
  expect(marker.getAttribute("role")).toBe("img");
  expect(marker.hidden).toBe(true);
  expect(parent.contains(marker)).toBe(true);
});
