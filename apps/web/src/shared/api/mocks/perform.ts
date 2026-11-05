import { create, type PerformState, PerformStateSchema, ServerMessageSchema } from "@loft/protocol";

/** Explicitly injected test source; never changes the mock world's M5 behavior unless supplied. */
export function createPerformMock() {
  const states = new Map<string, PerformState>();
  const listeners = new Set<(studioId: string) => void>();
  const read = (studioId: string) => states.get(studioId) ?? create(PerformStateSchema, { studioId, version: 1n });
  const update = (studioId: string, patch: Partial<PerformState>) => {
    const previous = read(studioId);
    states.set(
      studioId,
      create(PerformStateSchema, {
        ...previous,
        ...patch,
        studioId,
        version: previous.version + 1n,
      }),
    );
    listeners.forEach((listener) => listener(studioId));
  };
  return {
    read,
    setStage(studioId: string, itemId: string, performerUserId: string) {
      update(studioId, {
        itemId,
        performerUserId,
        performerConnected: itemId !== "",
        talkbackEnabled: true,
        talkbackUserIds: [],
      });
    },
    hold(studioId: string, userId: string, holding: boolean) {
      const state = read(studioId);
      if (!state.itemId || !state.talkbackEnabled || state.performerUserId === userId) return;
      const holders = new Set(state.talkbackUserIds);
      if (holding) holders.add(userId);
      else holders.delete(userId);
      update(studioId, { talkbackUserIds: [...holders] });
    },
    setEnabled(studioId: string, userId: string, enabled: boolean) {
      const state = read(studioId);
      if (!state.itemId || state.performerUserId !== userId) return;
      update(studioId, {
        talkbackEnabled: enabled,
        talkbackUserIds: enabled ? state.talkbackUserIds : [],
      });
    },
    onChange(listener: (studioId: string) => void) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
  };
}
export type PerformMock = ReturnType<typeof createPerformMock>;
export const performStateMessage = (state: PerformState, worldId: string) =>
  create(ServerMessageSchema, {
    seq: 0n,
    scope: { worldId, studioId: state.studioId },
    body: { case: "performState", value: state },
  });
