import { describe, expect, it } from "vitest";

import { frameCamera, horizontalFollowOffset, pixelAlignedScroll } from "./camera-frame";

/** Today's hall (12×7 tiles) and the framed one B1 ships (14×8); the rule must not care which. */
const HALL = { mapW: 384, mapH: 224 };
const FRAMED_HALL = { mapW: 448, mapH: 256 };

describe("frameCamera (R4)", () => {
  it("1920×1080: zoom 4, the hall centred on both axes", () => {
    expect(frameCamera({ viewW: 1920, viewH: 1080 }, HALL)).toEqual({
      zoom: 4,
      viewport: { x: 192, y: 92, width: 1536, height: 896 },
      follow: { x: false, y: false },
    });
  });

  it("1920×1080 with the framed hall: still the largest integer zoom that fits both axes", () => {
    expect(frameCamera({ viewW: 1920, viewH: 1080 }, FRAMED_HALL)).toEqual({
      zoom: 4,
      viewport: { x: 64, y: 28, width: 1792, height: 1024 },
      follow: { x: false, y: false },
    });
  });

  it("1366×768: zoom 3 (the smaller axis decides), centred", () => {
    expect(frameCamera({ viewW: 1366, viewH: 768 }, HALL)).toEqual({
      zoom: 3,
      viewport: { x: 107, y: 48, width: 1152, height: 672 },
      follow: { x: false, y: false },
    });
  });

  it("390×844: fit would be 1, the floor of 2 wins; follows on x, centred on y", () => {
    expect(frameCamera({ viewW: 390, viewH: 844 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 0, y: 198, width: 390, height: 448 },
      follow: { x: true, y: false },
    });
  });

  it("a map exactly fitting the view fills it with no offset and no scrolling", () => {
    expect(frameCamera({ viewW: 768, viewH: 448 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 0, y: 0, width: 768, height: 448 },
      follow: { x: false, y: false },
    });
  });

  it("larger than the view on x only: follows on x, centred on y", () => {
    expect(frameCamera({ viewW: 500, viewH: 1000 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 0, y: 276, width: 500, height: 448 },
      follow: { x: true, y: false },
    });
  });

  it("larger than the view on y only: centred on x, follows on y", () => {
    expect(frameCamera({ viewW: 1000, viewH: 300 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 116, y: 0, width: 768, height: 300 },
      follow: { x: false, y: true },
    });
  });

  it("larger on both axes: follows on both, the viewport is the whole view", () => {
    expect(frameCamera({ viewW: 300, viewH: 200 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 0, y: 0, width: 300, height: 200 },
      follow: { x: true, y: true },
    });
  });

  it("never zooms past 4, and only ever by whole numbers", () => {
    const frame = frameCamera({ viewW: 4000, viewH: 3000 }, HALL);
    expect(frame.zoom).toBe(4);
    expect(frame.viewport).toEqual({ x: 1232, y: 1052, width: 1536, height: 896 });
    for (const [w, h] of [
      [1000, 700],
      [1234, 567],
      [801, 451],
    ] as const) {
      expect(Number.isInteger(frameCamera({ viewW: w, viewH: h }, HALL).zoom)).toBe(true);
    }
  });

  it("an odd leftover rounds the offset down to a whole pixel", () => {
    expect(frameCamera({ viewW: 769, viewH: 449 }, HALL).viewport).toEqual({ x: 0, y: 0, width: 768, height: 448 });
  });

  it("an empty view (hidden canvas) or an empty map does not divide by zero", () => {
    expect(frameCamera({ viewW: 0, viewH: 0 }, HALL)).toEqual({
      zoom: 2,
      viewport: { x: 0, y: 0, width: 0, height: 0 },
      follow: { x: true, y: true },
    });
    expect(frameCamera({ viewW: 800, viewH: 600 }, { mapW: 0, mapH: 0 }).zoom).toBe(4);
  });
});

describe("shell safe framing", () => {
  for (const map of [FRAMED_HALL, { mapW: 256, mapH: 256 }]) for (const width of [900, 1024, 1366, 1920]) for (const right of [312, 408]) {
    it(`centres or follows within ${width}px with right inset ${right} and map width ${map.mapW}`, () => {
      const insets = { top: 160, right, bottom: 140, left: 12 };
      const height = width === 1920 ? 1080 : 768;
      const safeW = width, safeH = height - 300;
      const result = frameCamera({ viewW: width, viewH: height }, map, insets);
      const zoom = Math.max(2, Math.min(4, Math.floor(Math.min(safeW / map.mapW, safeH / map.mapH))));
      expect(result.zoom).toBe(zoom);
      expect(result.viewport).toEqual({ x: Math.floor(Math.max(0, safeW - map.mapW * zoom) / 2), y: 160 + Math.floor(Math.max(0, safeH - map.mapH * zoom) / 2), width: Math.min(safeW, map.mapW * zoom), height: Math.min(safeH, map.mapH * zoom) });
      expect(result.follow).toEqual({ x: map.mapW * zoom > safeW, y: map.mapH * zoom > safeH });
    });
  }
  it("zero insets preserve the original calculation", () => {
    expect(frameCamera({ viewW: 1366, viewH: 768 }, HALL, { top: 0, right: 0, bottom: 0, left: 0 })).toEqual(frameCamera({ viewW: 1366, viewH: 768 }, HALL));
  });
});

describe("horizontal panel avoidance", () => {
  for (const width of [1024, 1366, 1920]) for (const right of [312, 408]) {
    it(`keeps full avatar bounds before the panel at ${width}/${right}`, () => {
      const frame = frameCamera({ viewW: width, viewH: 1080 }, FRAMED_HALL, { top: 160, bottom: 140, left: 12, right });
      for (const avatarX of [32, 224, 416]) {
        const offset = horizontalFollowOffset(frame, 448, avatarX, width - right);
        const screenRight = frame.viewport.x + frame.viewport.width / 2 + (16 + offset) * frame.zoom;
        expect(screenRight).toBeLessThanOrEqual(width - right);
      }
    });
  }
  it("retains a centred fitting map until the avatar needs clearance", () => {
    const frame = frameCamera({ viewW: 1920, viewH: 1080 }, FRAMED_HALL);
    expect(horizontalFollowOffset(frame, 448, 144, 1500)).toBe(144 - 224);
  });
});


it("aligns fractional bounded camera transforms so adjacent tile edges cannot leave a background row", () => {
  for (const zoom of [2, 3, 4]) {
    const scroll = { x: -138, y: -139 - 1 / 3 };
    const matrix = { x: 0.5, y: -29.5 };
    const origin = { x: scroll.x - matrix.x / zoom, y: scroll.y - matrix.y / zoom };
    const aligned = pixelAlignedScroll(origin, scroll, zoom);
    const net = { x: matrix.x - aligned.x * zoom, y: matrix.y - aligned.y * zoom };
    expect(net.x).toBeCloseTo(Math.round(net.x), 10);
    expect(net.y).toBeCloseTo(Math.round(net.y), 10);
    // Both adjacent quads reach exactly the same raster edge, without a half-pixel tie.
    const edge = net.y + 128 * zoom;
    expect(edge).toBeCloseTo(Math.round(edge), 10);
  }
});

it("frames a 16 by 12 studio fully at desktop integer zoom", () => {
  const frame = frameCamera({ viewW: 1920, viewH: 1080 }, { mapW: 512, mapH: 384 });
  expect(frame.zoom).toBe(2);
  expect(frame.follow).toEqual({ x: false, y: false });
  expect(frame.viewport.width).toBe(1024);
  expect(frame.viewport.height).toBe(768);
});
it("follows a 16 by 12 studio at phone width, clamping at both horizontal edges", () => {
  const frame = frameCamera({ viewW: 412, viewH: 800 }, { mapW: 512, mapH: 384 });
  expect(frame.zoom).toBe(2);
  expect(frame.follow).toEqual({ x: true, y: false });
  for (const x of [48, 256, 464]) {
    const offset = horizontalFollowOffset(frame, 512, x, 412);
    const cameraCentre = x - offset;
    expect(cameraCentre).toBeGreaterThanOrEqual(103);
    expect(cameraCentre).toBeLessThanOrEqual(409);
  }
});
