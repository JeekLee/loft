type Listener = (...args: unknown[]) => void;

/** The part of Phaser's `LoaderPlugin` used here (kept Phaser-free so it is tested without a game). */
export type LoaderLike = {
  once(event: string, fn: Listener): unknown;
  off(event: string, fn: Listener): unknown;
  start(): void;
};

/**
 * Starts the queued loads and settles when the loader is done: rejects if any file failed. Phaser emits
 * COMPLETE after a FILE_LOAD_ERROR too, so waiting on COMPLETE alone draws a missing texture (KI-010).
 * The caller passes Phaser's event names (`Phaser.Loader.Events.COMPLETE`, `FILE_LOAD_ERROR`).
 */
export function startLoading(loader: LoaderLike, events: { complete: string; fileError: string }): Promise<void> {
  return new Promise((resolve, reject) => {
    let failed: unknown = null;
    const onError: Listener = (file) => {
      failed ??= file;
    };
    loader.once(events.fileError, onError);
    loader.once(events.complete, () => {
      loader.off(events.fileError, onError);
      if (failed === null) resolve();
      else reject(new Error(`texture failed to load: ${describe(failed)}`));
    });
    loader.start();
  });
}

function describe(file: unknown): string {
  if (typeof file === "object" && file !== null) {
    const { src, url, key } = file as { src?: unknown; url?: unknown; key?: unknown };
    for (const value of [src, url, key]) if (typeof value === "string") return value;
  }
  return String(file);
}
