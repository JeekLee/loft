import { useEffect } from "react";

import { bindConnectionStore } from "@/entities/connection";
import { isOnboarded, useViewer } from "@/entities/viewer";
import { createSocketClient, type SocketClient } from "@/shared/api/realtime";
import { clientEnv } from "@/shared/config/client-env";

export type CreateRealtimeClient = () => SocketClient;

/** Real clock and randomness are injected here and nowhere else. */
const createDefaultClient: CreateRealtimeClient = () =>
  createSocketClient({ url: clientEnv.wsUrl, now: () => Date.now(), random: Math.random });

/**
 * Composition root for the realtime socket, mirrored into the connection store. The server
 * rejects `/ws` without an onboarded session, so the socket runs only while the viewer is
 * logged in and onboarded, and stops when the viewer becomes `null` (logout, delete, any 401).
 * `createClient: null` turns the socket off (tests).
 */
export function useRealtimeConnection(createClient: CreateRealtimeClient | null = createDefaultClient): void {
  const { data: viewer } = useViewer();
  const active = createClient !== null && isOnboarded(viewer);

  useEffect(() => {
    if (!active || createClient === null) return;
    const client = createClient();
    const unbind = bindConnectionStore(client);
    client.connect();
    return () => {
      client.disconnect();
      unbind();
    };
  }, [active, createClient]);
}
