import { useEffect } from "react";

import { bindConnectionStore } from "@/entities/connection";
import { createSocketClient } from "@/shared/api/realtime";
import { clientEnv } from "@/shared/config/client-env";

/**
 * Composition root for the realtime socket: one client for the app's
 * lifetime, mirrored into the connection store. Real clock and randomness
 * are injected here and nowhere else.
 */
export function useRealtimeConnection(): void {
  useEffect(() => {
    const client = createSocketClient({ url: clientEnv.wsUrl, now: () => Date.now(), random: Math.random });
    const unbind = bindConnectionStore(client);
    client.connect();
    return () => {
      client.disconnect();
      unbind();
    };
  }, []);
}
