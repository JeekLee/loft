import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";

import { bindConnectionStore, useConnectionStore } from "@/entities/connection";
import { myStudioQueryKey } from "@/entities/studio";
import { isOnboarded, useViewer, type Viewer, viewerQueryKey } from "@/entities/viewer";
import { bindWorldSession, type World } from "@/entities/world";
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
 * When the server rejects the socket (close 4401 after logout/delete, or a failed handshake) the
 * viewer is re-fetched: a 401 there turns it into `null`, which stops the socket and sends the
 * route guard to `/login`; after a 4401 with a still-onboarded viewer the socket resumes (with backoff).
 * Every failed handshake re-checks (at most once per backoff step, capped at 30 s), so a session
 * that expires during an outage still ends at `/login`. `createClient: null` turns the socket off (tests).
 * A 4409 (`replaced`: the same user opened the world in another tab) is not a session problem: nothing is
 * re-checked, the client stays stopped and the connection store offers `useHere()`, which resumes it.
 * The `world` is bound to each client: JoinWorld on every open (re-join + Snapshot after a reconnect), reset
 * when the client stops. A live StudioNotice (M4) invalidates the viewer's studio query.
 */
export function useRealtimeConnection(
  createClient: CreateRealtimeClient | null = createDefaultClient,
  world: World | null = null,
): void {
  const queryClient = useQueryClient();
  const { data: viewer } = useViewer();
  const active = createClient !== null && isOnboarded(viewer);

  useEffect(() => {
    if (!active || createClient === null) return;
    const client = createClient();
    const unbind = bindConnectionStore(client);
    const unbindWorld = world ? bindWorldSession(world, client) : () => {};
    // M4: a live allocation result means the viewer's studio state changed (notice cards, settings).
    const offStudioNotice = world?.onStudioNotice(() => void queryClient.invalidateQueries({ queryKey: myStudioQueryKey }));
    let stopped = false;
    const offRejected = client.onRejected((reason) => {
      if (reason === "replaced") {
        useConnectionStore.setState({
          replaced: {
            useHere: () => {
              useConnectionStore.setState({ replaced: null });
              if (!stopped) client.resume();
            },
          },
        });
        return;
      }
      void queryClient.invalidateQueries({ queryKey: viewerQueryKey }).then(() => {
        // A 4401 stops the client. If the session turns out to be fine (e.g. the socket was tied to a rotated
        // session id), connect again; a gone session makes the viewer null and this effect tears down instead.
        if (!stopped && reason === "unauthenticated" && isOnboarded(queryClient.getQueryData<Viewer | null>(viewerQueryKey))) {
          // Through the normal backoff, so a server that keeps answering 4401 is not hammered (review U5 N1).
          client.resume();
        }
      });
    });
    client.connect();
    return () => {
      stopped = true;
      useConnectionStore.setState({ replaced: null });
      client.disconnect();
      offRejected();
      offStudioNotice?.();
      unbind();
      unbindWorld();
    };
  }, [active, createClient, queryClient, world]);
}
