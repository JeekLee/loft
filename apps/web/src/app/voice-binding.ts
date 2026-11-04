import type { ServerMessage } from "@loft/protocol";

import type { Voice } from "@/entities/voice";
import type { World, WorldState } from "@/entities/world";
import type { SocketClient } from "@/shared/api/realtime";
import { recordClientEvent } from "@/shared/lib/telemetry";

type VoiceLifecycle = Pick<Voice, "worldJoined" | "worldOffline" | "floorChanged" | "receiveAudibleSet" | "leave">;

/**
 * Binds the voice session to the world session (M3 V6): voice starts when the world join succeeds (JoinWorld →
 * Snapshot), fails closed while the world socket is down (R19), resets on a floor change, and leaves when the join
 * is refused or the binding ends (logout, account deleted, 4409 takeover, unmount: the realtime connection unbinds).
 * `VoiceAudibleSet` is a direct message (seq 0) that the world store ignores: it is passed on only for my current
 * world and floor. Bind after `bindWorldSession`, so the world has applied a Snapshot before voice reads it.
 */
export function bindVoiceSession(voice: VoiceLifecycle, world: World, client: Pick<SocketClient, "onMessage">): () => void {
  const offWorld = world.store.subscribe((state: WorldState, previous: WorldState) => {
    if (state.status === previous.status) {
      if (state.status === "joined" && state.floor?.floorId !== previous.floor?.floorId) voice.floorChanged();
      return;
    }
    if (state.status === "joined" && previous.status === "joining" && state.selfUserId !== null) {
      voice.worldJoined(state.selfUserId);
    } else if (state.status === "joined" && previous.status === "resyncing") {
      // A Snapshot after a seq gap on the same floor; a different floor is a floor change.
      if (state.floor?.floorId !== previous.floor?.floorId) voice.floorChanged();
    } else if (state.status === "offline") {
      voice.worldOffline();
    } else if (state.status === "rejected" || state.status === "idle") {
      voice.leave();
    }
  });

  const offMessage = client.onMessage((message: ServerMessage) => {
    if (message.body.case !== "voiceAudibleSet") return;
    const { status, worldId, floor } = world.store.getState();
    const scope = message.scope;
    const current = (status === "joined" || status === "resyncing") && floor !== null;
    if (!current || scope?.worldId !== worldId || scope.floorId !== floor.floorId) {
      recordClientEvent("voice_audible_set_out_of_scope", { worldId: scope?.worldId, floorId: scope?.floorId, status });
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
