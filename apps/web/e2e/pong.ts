import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import type { WebSocketRoute } from "@playwright/test";

/**
 * Answers the client's Ping like the server does. Without it the client's Pong watchdog (M3 final review M1) treats
 * a routed socket as dead after two ping intervals (~10 s) and reconnects. Returns true when `data` was a Ping.
 */
export function answerPing(ws: WebSocketRoute, data: string | Buffer): boolean {
  if (typeof data === "string") return false;
  const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
  if (message.body.case !== "ping") return false;
  const pong = create(ServerMessageSchema, {
    body: { case: "pong", value: { clientSentAtMs: message.body.value.clientSentAtMs, serverNowMs: BigInt(Date.now()) } },
  });
  ws.send(Buffer.from(toBinary(ServerMessageSchema, pong)));
  return true;
}
