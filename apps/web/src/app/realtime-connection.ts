import { bindEaselSession } from "./easel-binding";
import { bindGatheringsSession } from "@/entities/gathering";
import { ClientMessageSchema, create } from "@loft/protocol";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";

import { bindConnectionStore, useConnectionStore } from "@/entities/connection";
import type { Perform } from "@/entities/perform";
import { isOnboarded, useViewer, type Viewer, viewerQueryKey } from "@/entities/viewer";
import type { Voice } from "@/entities/voice";
import { bindWorldSession, type World } from "@/entities/world";
import { createSocketClient, type SocketClient } from "@/shared/api/realtime";
import { clientEnv } from "@/shared/config/client-env";
import { features } from "@/shared/config/features";

import { bindNotificationsSession } from "./notifications-binding";
import { bindFriendsSession } from "./friends-binding";
import { bindMessagesSession } from "./messages-binding";
import { type AppPlayback, bindPlaybackSession } from "./playback-binding";
import { bindPerformSession, type PerformAudioPorts } from "./perform-binding";
import { bindVoiceSession } from "./voice-binding";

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
 * when the client stops. Notification changes refresh the viewer's studio query.
 * The `voice` session (M3, `null` when `features.voice` is off) follows the world: it starts on the join, fails
 * closed while the socket is down, and leaves on a 4409 takeover and whenever this effect tears down (logout,
 * account deleted, any 401, unmount) — `bindVoiceSession`.
 * The `playback` engine (M5) follows the world's place and takes
 * `PlaybackState` from the socket; `RequestPlayback` goes out on this client while it is the current one.
 */
export function useRealtimeConnection(
  createClient: CreateRealtimeClient | null = createDefaultClient,
  world: World | null = null,
  voice: Voice | null = null,
  playback: AppPlayback | null = null,
  perform: Perform | null = null,
  performAudio?: PerformAudioPorts,
): void {
  const queryClient = useQueryClient();
  const { data: viewer } = useViewer();
  const active = createClient !== null && isOnboarded(viewer);

  useEffect(() => {
    if (!active || createClient === null) return;
    const client = createClient();
    const unbind = bindConnectionStore(client);
    const unbindEasel = features.studioEvents ? bindEaselSession(queryClient, client) : () => {};
    const unbindGatherings = features.studioEvents ? bindGatheringsSession(queryClient, client) : () => {};
    const unbindFriends = bindFriendsSession(queryClient, client);
    const unbindNotifications = bindNotificationsSession(queryClient, client);
    // M22 R4: no message cache work at all with the flag off.
    const unbindMessages = features.messages ? bindMessagesSession(queryClient, client) : () => {};
    const unbindWorld = world ? bindWorldSession(world, client) : () => {};
    // After the world binding: voice reads the world state the Snapshot just produced.
    const unbindVoice = world && voice ? bindVoiceSession(voice, world, client) : () => {};
    const unbindPlayback = world && playback ? bindPlaybackSession(playback.session, world, client, document, false) : () => {};
    const detachPlayback = playback ? playback.requester.attach(client) : () => {};
    const unbindPerform =
      world && playback && perform
        ? bindPerformSession(perform, world, playback.session, client, performAudio)
        : () => {};
    let stopped = false;
    const offRejected = client.onRejected((reason) => {
      if (reason === "replaced") {
        // Another tab took the world; it takes voice too (LiveKit DUPLICATE_IDENTITY). "Use here" re-joins both.
        voice?.leave();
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
    // Visibility never pauses reconnects. A live socket refreshes its snapshot on return.
    let socketOpen = false;
    const sendAway = () => client.send(create(ClientMessageSchema, {
      body: { case: "setAway", value: { away: document.visibilityState === "hidden" } },
    }));
    const offVisibilityStatus = client.onStatus((status) => {
      socketOpen = status === "open";
      if (socketOpen && world) sendAway(); // world binding already sent JoinWorld on this open
    });
    let returnTimer: ReturnType<typeof setTimeout> | null = null;
    const clearReturn = () => { if (returnTimer !== null) clearTimeout(returnTimer); returnTimer = null; };
    const onVisibility = () => {
      if (!world) return;
      const visible = document.visibilityState === "visible";
      if (visible) {
        if (returnTimer !== null) return;
        returnTimer = setTimeout(() => { returnTimer = null; }, 100);
        // JoinWorld belongs to socket opens: rapid app switching must not spend its 1/s admission budget
        // or restart voice. The current membership resumes through the existing snapshot response path.
        if (socketOpen) client.send(create(ClientMessageSchema, { body: { case: "requestSnapshot", value: {} } }));
      }
      else clearReturn();
      if (socketOpen) sendAway();
      playback?.session.visibilityChanged(visible);
    };
    // Open precedes the actor acknowledgement. Reassert after every accepted baseline too:
    // this covers reconnect/resume in a studio and a visibility change during the join.
    const offAwayBaseline = world?.store.subscribe((state, previous) => {
      if (socketOpen && state.status === "joined" && state.snapshots !== previous.snapshots) sendAway();
    });
    // Mobile return events can arrive without visibilitychange; never clear away while hidden.
    const onReturn = () => {
      if (document.visibilityState === "visible") onVisibility();
    };
    const onPageHide = (event: PageTransitionEvent) => {
      if (event.persisted) return; // bfcache keeps the session; backgrounding remains away
      stopped = true;
      client.disconnect(); // LEAVING, with reconnect and ping timers cancelled
    };
    window.addEventListener("pagehide", onPageHide);
    window.addEventListener("pageshow", onReturn);
    window.addEventListener("focus", onReturn);
    document.addEventListener("visibilitychange", onVisibility);
    client.connect();
    return () => {
      stopped = true;
      clearReturn();
      window.removeEventListener("pagehide", onPageHide);
      window.removeEventListener("pageshow", onReturn);
      window.removeEventListener("focus", onReturn);
      offAwayBaseline?.();
      document.removeEventListener("visibilitychange", onVisibility);
      offVisibilityStatus();
      useConnectionStore.setState({ replaced: null });
      client.disconnect();
      offRejected();
      unbindFriends();
      unbindGatherings();
      unbindEasel();
      unbindNotifications();
      unbindMessages();
      unbind();
      unbindPerform();
      unbindVoice();
      detachPlayback();
      unbindPlayback();
      unbindWorld();
    };
  }, [active, createClient, queryClient, world, voice, playback, perform, performAudio]);
}
