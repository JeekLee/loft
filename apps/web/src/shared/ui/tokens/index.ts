import { color } from "./color";
import { font } from "./font";
import { layout, wideLayoutQuery } from "./layout";
import { radius } from "./radius";
import { spacing } from "./spacing";

/** Single source of truth for color, spacing, font and radius. Tailwind's theme is built from this. */
export const tokens = { color, spacing, font, radius, layout } as const;

export type Tokens = typeof tokens;
export { color, font, layout, radius, spacing, wideLayoutQuery };
