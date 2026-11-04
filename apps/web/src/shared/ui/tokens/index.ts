import { color } from "./color";
import { font } from "./font";
import { radius } from "./radius";
import { spacing } from "./spacing";

/** Single source of truth for color, spacing, font and radius. Tailwind's theme is built from this. */
export const tokens = { color, spacing, font, radius } as const;

export type Tokens = typeof tokens;
export { color, font, radius, spacing };
