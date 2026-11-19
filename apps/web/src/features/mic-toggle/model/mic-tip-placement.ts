const CLEARANCE = 12;

/** Keep the tip above both the microphone and the collapsed phone sheet. */
export function micTipPosition(width: number, height: number, mic: { left: number; top: number }, sheet?: { top: number }) {
  const tipWidth = Math.min(320, width - 32);
  return {
    left: Math.max(16, Math.min(mic.left, width - 16 - tipWidth)),
    bottom: height - Math.min(mic.top, sheet?.top ?? mic.top) + CLEARANCE,
  };
}
