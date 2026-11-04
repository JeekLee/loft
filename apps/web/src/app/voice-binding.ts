import type { ServerMessage } from "@loft/protocol";

import type { Voice } from "@/entities/voice";
import { currentScopeKey, inCurrentScope, type World, type WorldState } from "@/entities/world";
import type { SocketClient } from "@/shared/api/realtime";
import { recordClientEvent } from "@/shared/lib/telemetry";

type VoiceLifecycle = Pick<Voice, "worldJoined" | "worldOffline" | "floorChanged" | "receiveAudibleSet" | "leave">;

/**
 * Binds the voice session to the world session (M3 V6): voice starts when the world join succeeds (JoinWorld →
 * Snapshot), fails closed while the world socket is down (R19), resets on a change of place, and leaves when the join
 * is refused or the binding ends (logout, account deleted, 4409 takeover, unmount: the realtime connection unbinds).
 * A place is the world store's scope key (`floor:<id>` or `studio:<id>`, M4): entering or leaving a studio keeps the
 * door's floor id, so voice is reset on the key, not the floor id (final review I1).
 * `VoiceAudibleSet` is a direct message (seq 0) that the world store ignores: it is passed on only for my current
 * scope — the floor (floor id, no studio) or the room (studio id, no floor), as `inCurrentScope` decides for every
 * other world event. Bind after `bindWorldSession`, so the world has applied a Snapshot before voice reads it.
 */
export function bindVoiceSession(voice: VoiceLifecycle, world: World, client: Pick<SocketClient, "onMessage">): () => void {
  const offWorld = world.store.subscribe((state: WorldState, previous: WorldState) => {
    const moved = currentScopeKey(state) !== currentScopeKey(previous);
    if (state.status === previous.status) {
      if (state.status === "joined" && moved) voice.floorChanged();
      return;
    }
    if (state.status === "joined" && previous.status === "joining" && state.selfUserId !== null) {
      voice.worldJoined(state.selfUserId);
    } else if (state.status === "joined" && previous.status === "resyncing") {
      // A Snapshot after a seq gap in the same place; another floor or room is a change of place.
      if (moved) voice.floorChanged();
    } else if (state.status === "offline") {
      voice.worldOffline();
    } else if (state.status === "rejected" || state.status === "idle") {
      voice.leave();
    }
  });

  const offMessage = client.onMessage((message: ServerMessage) => {
    if (message.body.case !== "voiceAudibleSet") return;
    const state = world.store.getState();
    const scope = message.scope;
    const current = state.status === "joined" || state.status === "resyncing";
    if (!current || !inCurrentScope(scope, state)) {
      recordClientEvent("voice_audible_set_out_of_scope", {
        worldId: scope?.worldId,
        floorId: scope?.floorId,
        studioId: scope?.studioId,
        status: state.status,
      });
      return;
    }
    voice.receiveAudibleSet(message.body.value);
  });

  return () => {
    offWorld();
    offMessage();
    voice.leave();
  };
}
