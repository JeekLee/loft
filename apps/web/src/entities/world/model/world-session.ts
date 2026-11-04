import type { SocketClient } from "@/shared/api/realtime";

import type { World } from "./world";

/**
 * Wires a world to a socket client: JoinWorld on every open (so a reconnect re-joins and gets a fresh
 * Snapshot, never an event replay), every decoded message into the world, offline on close. Bind before
 * `client.connect()`. Returns an unbind function that also resets the world.
 */
export function bindWorldSession(world: World, client: Pick<SocketClient, "onStatus" | "onMessage" | "send">): () => void {
  const offStatus = client.onStatus((status) => {
    if (status === "open") world.connected(client.send);
    else if (status === "closed") world.disconnected();
  });
  const offMessage = client.onMessage(world.receive);
  return () => {
    offStatus();
    offMessage();
    world.dispose();
  };
}
