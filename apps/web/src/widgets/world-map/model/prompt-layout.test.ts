import { describe, expect, it } from "vitest";

import { layoutPrompt } from "./prompt-layout";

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
