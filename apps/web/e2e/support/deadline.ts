/**
 * Races an in-page wait against a Node-side timer. In-page loops check their deadline only inside
 * `requestAnimationFrame`, which never fires on a hidden page or under a paused fake clock; without this race such a
 * wait would hang until the test timeout with no helper message (M21 H review M2).
 */
export async function withDeadline<T>(work: Promise<T>, ms: number, timedOut: () => T): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  // The loser of the race may still reject later (page closed); mark it handled.
  void work.catch(() => undefined);
  const late = new Promise<T>(resolve => { timer = setTimeout(() => resolve(timedOut()), ms); });
  try {
    return await Promise.race([work, late]);
  } finally {
    clearTimeout(timer);
  }
}

/** Grace on top of an in-page budget before the Node-side timer declares that rAF never ran. */
export const RAF_GRACE_MS = 1_000;
