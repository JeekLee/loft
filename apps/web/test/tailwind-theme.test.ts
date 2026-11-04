import { describe, expect, it } from "vitest";

import { tokens } from "../src/shared/ui/tokens";
import tailwindConfig from "../tailwind.config";

describe("tailwind theme", () => {
  const theme = tailwindConfig.theme ?? {};

  it("takes colors, spacing, fonts and radii only from tokens (no tailwind defaults)", () => {
    expect(theme.colors).toEqual(tokens.color);
    expect(theme.spacing).toEqual(tokens.spacing);
    expect(theme.fontFamily).toEqual(tokens.font.family);
    expect(theme.fontSize).toEqual(tokens.font.size);
    expect(theme.borderRadius).toEqual(tokens.radius);
  });

  it("takes the responsive layout (breakpoint, shell columns, drawer width) from tokens", () => {
    const extend = (theme as { extend?: Record<string, unknown> }).extend ?? {};
    expect(extend.screens).toEqual({ panel: tokens.layout.breakpoint.panel });
    expect(extend.gridTemplateColumns).toEqual(tokens.layout.gridTemplateColumns);
    expect(extend.width).toEqual(tokens.layout.width);
  });

  it("does not extend the default theme for token-owned keys", () => {
    const extend: unknown = (theme as { extend?: unknown }).extend ?? {};
    for (const key of ["colors", "spacing", "fontFamily", "fontSize", "borderRadius"]) {
      expect(extend).not.toHaveProperty(key);
    }
  });
});
