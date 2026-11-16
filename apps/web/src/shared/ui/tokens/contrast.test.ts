import { describe, expect, it } from "vitest";

import { color } from "./color";
import { contrastRatio } from "./contrast";

/** WCAG 2.x AA for normal-size text. */
const AA = 4.5;

describe("color tokens (direction A, Midnight Studio)", () => {
  it("are exactly the approved palette", () => {
    expect(color.bg).toBe("#15121d");
    expect(color.surface).toEqual({ DEFAULT: "#221d2e", raised: "#2f2840" });
    expect(color.border).toEqual({ DEFAULT: "#3a3250" });
    expect(color.text).toEqual({ DEFAULT: "#ece6f5", muted: "#a99fbb" });
    expect(color.primary).toEqual({ DEFAULT: "#b46cff", on: "#15121d" });
    expect(color.accent).toBe("#ff5c8a");
    expect(color.warm).toBe("#ffb454");
    expect(color.live).toBe("#5ee3a1");
    expect(color.danger).toBe("#ff6b6b");
    expect(color.message).toBe("#9fb7ff");
  });
});

describe("contrastRatio", () => {
  it("is 21 for black on white and 1 for equal colors", () => {
    expect(contrastRatio("#000000", "#ffffff")).toBeCloseTo(21, 5);
    expect(contrastRatio("#ffffff", "#000000")).toBeCloseTo(21, 5);
    expect(contrastRatio("#b46cff", "#b46cff")).toBeCloseTo(1, 5);
  });
});

describe("WCAG AA contrast of the required pairs", () => {
  // Ratios at the time of writing: 15.14, 7.36, 6.52, 13.41, 5.75, 5.75.
  const pairs: [string, string, string][] = [
    ["primary on surface", color.primary.DEFAULT, color.surface.DEFAULT],
    ["text on raised", color.text.DEFAULT, color.surface.raised],
    ["muted on raised", color.text.muted, color.surface.raised],
    ["text on bg", color.text.DEFAULT, color.bg],
    ["textMuted on bg", color.text.muted, color.bg],
    ["textMuted on surface", color.text.muted, color.surface.DEFAULT],
    ["text on surface", color.text.DEFAULT, color.surface.DEFAULT],
    ["text on primary", color.primary.on, color.primary.DEFAULT],
    ["primary on bg", color.primary.DEFAULT, color.bg],
    ["message icon on bg", color.message, color.bg],
  ];

  it.each(pairs)("%s passes AA (4.5:1)", (_name, foreground, background) => {
    expect(contrastRatio(foreground, background)).toBeGreaterThanOrEqual(AA);
  });

  it("the Google button text passes AA on its fill", () => {
    expect(contrastRatio(color.google.text, color.google.fill)).toBeGreaterThanOrEqual(AA);
  });
});

// M12's user-approved INK nameplates, including all four newly added fills.
it.each(Object.entries(color.doorPlate))("INK text passes AA on %s door plate", (_name, fill) => {
  expect(contrastRatio(color.bg, fill)).toBeGreaterThanOrEqual(AA);
});
