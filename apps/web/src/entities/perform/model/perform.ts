import type { PerformState } from "@loft/protocol";
import { createStore } from "zustand/vanilla";

import type { SongAnchor } from "@/shared/lib/audio";

/** F8 adapter: open resolves true only after a measured or estimated device value was saved. */
export type PerformCalibration = {
  getLatency(): number | null;
  open(): Promise<boolean>;
};
/** The F5 anchor instance must be shared by accompaniment and F7; never make another timeline here. */
export type PerformSongAnchor = SongAnchor;
export type ListenerAlignment = "aligned" | "pending" | "fallback";
export type PerformView = {
  listenerAlignment: ListenerAlignment;
  studioId: string | null;
  stage: PerformState | null;
  active: PerformState | null;
  playingItemId: string | null;
  turnItemId: string | null;
};

export function createPerform(calibration?: PerformCalibration) {
  const store = createStore<PerformView>()(() => ({
    listenerAlignment: "pending",
    studioId: null,
    stage: null,
    active: null,
    playingItemId: null,
    turnItemId: null,
  }));
  const match = (stage: PerformState | null, id: string | null) =>
    stage?.itemId && stage.itemId === id ? stage : null;
  let sendHold: (holding: boolean) => void = () => {};
  let sendEnabled: (enabled: boolean) => void = () => {};
  return {
    store,
    calibration,
    setScope(studioId: string | null) {
      if (store.getState().studioId === studioId) return;
      store.setState({
        listenerAlignment: "pending",
        studioId,
        stage: null,
        active: null,
        playingItemId: null,
        turnItemId: null,
      });
    },
    receive(stage: PerformState) {
      const state = store.getState();
      if (stage.studioId !== state.studioId || (state.stage !== null && stage.version <= state.stage.version)) return;
      store.setState({ stage, active: match(stage, state.playingItemId) });
    },
    setPlaying(playingItemId: string | null) {
      const state = store.getState();
      if (state.playingItemId === playingItemId) return;
      store.setState({
        listenerAlignment: "pending",
        playingItemId,
        active: match(state.stage, playingItemId),
      });
    },
    reset() {
      store.setState({
        listenerAlignment: "pending",
        studioId: null,
        stage: null,
        active: null,
        playingItemId: null,
        turnItemId: null,
      });
    },
    attach(hold: typeof sendHold, enabled: typeof sendEnabled) {
      sendHold = hold;
      sendEnabled = enabled;
      return () => {
        sendHold = () => {};
        sendEnabled = () => {};
      };
    },
    hold(holding: boolean) {
      sendHold(holding);
    },
    setTalkbackEnabled(enabled: boolean) {
      sendEnabled(enabled);
    },
  };
}
export type Perform = ReturnType<typeof createPerform>;
