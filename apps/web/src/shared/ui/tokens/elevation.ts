import { color } from "./color";
export const shadow = { floating: "0 16px 48px #00000066" } as const;
export const scrim = { window: { color: color.bg, opacity: 0.73 } } as const;

/** Background presence stays readable while the avatar recedes. */
export const presenceOpacity = { active: 1, away: 0.5 } as const;
