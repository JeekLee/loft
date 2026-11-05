export function createTalkbackHold(mic: {
  isOn(): boolean;
  enable(): Promise<unknown>;
  disable(): Promise<void>;
  send(holding: boolean): void;
}) {
  let lease: { restoreOn: boolean } | null = null;
  let pending = Promise.resolve();
  return {
    press() {
      if (lease) return;
      const current = { restoreOn: false };
      lease = current;
      mic.send(true);
      // Serialize device operations: an earlier release must finish before the next hold opens the mic.
      pending = pending
        .then(async () => {
          current.restoreOn = mic.isOn();
          if (!current.restoreOn) await mic.enable();
        })
        .catch(() => {});
    },
    release() {
      if (!lease) return;
      const current = lease;
      lease = null;
      mic.send(false);
      pending = pending
        .then(async () => {
          if (!current.restoreOn) await mic.disable();
        })
        .catch(() => {});
    },
    settled: () => pending,
  };
}
