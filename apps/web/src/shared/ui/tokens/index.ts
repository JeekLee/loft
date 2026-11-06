import { line, chamfer, focus, target, space } from "./line";
import { shadow, scrim, presenceOpacity } from "./elevation";
import { layer } from "./layer";
import { color } from "./color";
import { font } from "./font";
import { layout, wideLayoutQuery, phoneLayoutQuery } from "./layout";
import { radius } from "./radius";
import { spacing } from "./spacing";

/** Single source of truth for color, spacing, font and radius. Tailwind's theme is built from this. */
export const tokens = {
  color,
  spacing,
  font,
  radius,
  layout,
  line,
  chamfer,
  focus,
  target,
  space,
  shadow,
  scrim,
  layer,
  presenceOpacity,
} as const;

export type Tokens = typeof tokens;
export { color, font, layout, radius, spacing, wideLayoutQuery, phoneLayoutQuery };

export { line, chamfer, focus, target, space, shadow, scrim, layer, presenceOpacity };

export { doorPlate, doorPreview } from "./door-plate";
