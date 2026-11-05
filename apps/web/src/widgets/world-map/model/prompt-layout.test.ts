import { describe, expect, it } from "vitest";

import { layoutPrompt, promptTextStyle, avoidPromptOverlays } from "./prompt-layout";

describe("interaction prompt bounds", () => {
  for (const zoom of [2, 3, 4]) {
    it(`keeps the complete text inside the camera at zoom ${zoom}, including every edge`, () => {
      const viewport = { x: 20, y: 30, width: 390 / zoom, height: 600 / zoom };
      const size = { width: 152, height: 22 };
      for (const anchor of [{ x: 0, y: 0 }, { x: 500, y: 500 }, { x: 75, y: 80 }]) {
        const p = layoutPrompt(anchor, size, viewport, zoom);
        expect(p.x).toBeGreaterThanOrEqual(viewport.x + 4 / zoom);
        expect(p.y).toBeGreaterThanOrEqual(viewport.y + 4 / zoom);
        expect(p.x + size.width / zoom).toBeLessThanOrEqual(viewport.x + viewport.width - 4 / zoom + 1e-9);
        expect(p.y + size.height / zoom).toBeLessThanOrEqual(viewport.y + viewport.height - 4 / zoom + 1e-9);
      }
    });
  }
});

describe("below-feet layout", () => {
  for (const zoom of [2, 3, 4]) {
    it(`separates the prompt from names, bubbles and emotes at zoom ${zoom}`, () => {
      const viewport = { x: 0, y: 0, width: 390 / zoom, height: 600 / zoom };
      const size = { width: 152, height: 22 };
      for (const x of [1 / zoom, viewport.width / 2, viewport.width - 1 / zoom]) {
        for (const y of [100 / zoom, viewport.height - 1 / zoom]) {
          const feet = { x, y };
          const p = layoutPrompt(feet, size, viewport, zoom);
          const rect = { ...p, width: size.width / zoom, height: size.height / zoom };
          // Shortest seated head-to-feet distance, then name, bubble and emote upwards.
          for (const [offset, height] of [[22 + 4, 16 / zoom], [22 + 4 + 17 / zoom, 40 / zoom], [22 + 4 + 58 / zoom, 24 / zoom]] as const) {
            const other = { x: x - 90 / zoom, y: y - offset - height, width: 180 / zoom, height };
            expect(rect.y >= other.y + other.height || rect.x >= other.x + other.width || rect.x + rect.width <= other.x).toBe(true);
          }
          expect(rect.x).toBeGreaterThanOrEqual(0);
          expect(rect.y).toBeGreaterThanOrEqual(0);
          expect(rect.x + rect.width).toBeLessThanOrEqual(viewport.width);
          expect(rect.y + rect.height).toBeLessThanOrEqual(viewport.height);
          if (y === 100 / zoom) {
            expect((p.y - y) * zoom).toBeCloseTo(8);
            if (x === viewport.width / 2) expect(p.x + rect.width / 2).toBeCloseTo(x);
          }
        }
      }
    });
  }
});

it("reserves full ink bounds, including a negative leading bearing and font ascent", () => {
  expect(promptTextStyle({ width: 90, actualBoundingBoxLeft: 11, actualBoundingBoxRight: 102,
    actualBoundingBoxAscent: 12, actualBoundingBoxDescent: 3 })).toEqual({
    padding: { left: 19, right: 20, top: 4, bottom: 4 },
    metrics: { ascent: 12, descent: 3, fontSize: 15 },
  });
});


it("keeps interaction text clear of floating controls and the right panel", () => {
  const viewport = { x: 0, y: 0, width: 960, height: 540 };
  const size = { width: 150, height: 24 };
  const blockers = [{ x: 740, y: 60, width: 220, height: 460 }, { x: 0, y: 470, width: 960, height: 70 }];
  const position = avoidPromptOverlays({ x: 900, y: 500 }, size, viewport, 2, blockers);
  expect(position.x + size.width / 2).toBeLessThanOrEqual(740);
  expect(position.y + size.height / 2).toBeLessThanOrEqual(470);
});
