import type { Config } from "tailwindcss";

import { tokens } from "./src/shared/ui/tokens";

type Theme = NonNullable<Config["theme"]>;

/**
 * The theme comes only from `src/shared/ui/tokens`. Token-owned keys replace
 * Tailwind's defaults (not `extend`), so unknown values like `bg-red-500` don't exist.
 */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    colors: tokens.color as Theme["colors"],
    spacing: tokens.spacing as Theme["spacing"],
    fontFamily: tokens.font.family as unknown as Theme["fontFamily"],
    fontSize: tokens.font.size as unknown as Theme["fontSize"],
    borderRadius: tokens.radius as Theme["borderRadius"],
    // Layout keys extend Tailwind's defaults (not token-owned keys).
    extend: {
      screens: { panel: tokens.layout.breakpoint.panel },
      gridTemplateColumns: tokens.layout.gridTemplateColumns,
      width: tokens.layout.width,
      minHeight: tokens.layout.minHeight,
    },
  },
  plugins: [],
} satisfies Config;
