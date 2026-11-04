/**
 * Where a text-lyrics box (no timestamps) scrolls to: the song's progress mapped onto the box's scrollable height,
 * so the lyrics drift past slowly as the song plays (plan default).
 */
export function textLyricsScrollTop(positionMs: number, durationMs: number, scrollHeight: number, clientHeight: number): number {
  const room = scrollHeight - clientHeight;
  if (room <= 0 || durationMs <= 0) return 0;
  const progress = Math.min(1, Math.max(0, positionMs / durationMs));
  return Math.round(progress * room);
}
