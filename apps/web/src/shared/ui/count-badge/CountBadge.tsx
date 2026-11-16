/** The HUD count rule shared by the bell and ✉ (M20, M22 R21): nothing at 0, "9+" from 10. */
export const countBadgeText = (count: number): string | null => count <= 0 ? null : count > 9 ? "9+" : String(count);

/** The corner badge on a 44 px HUD button; the button's own label carries the exact count for screen readers. */
export function CountBadge({ count }: { count: number }) {
  const text = countBadgeText(count);
  return text ? <span aria-hidden="true" className="absolute -right-1 -top-1 flex h-5 min-w-5 items-center justify-center border-2 border-bg bg-danger px-1 text-xs font-semibold text-primary-on">{text}</span> : null;
}
