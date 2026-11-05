/** A remote track publication as the voice session sees it (`VoiceRoom` port, LiveKit stays in the adapter). */
export type RemotePublication = {
  /** Publisher's LiveKit identity = world participant id. */
  identity: string;
  sid: string;
  kind: "audio" | "video" | "other";
  /** The local "want" state (`RemoteTrackPublication.isDesired`). */
  subscribed: boolean;
  /** SFU permission revocation silences buffered perform PCM too; absent publications can still drain. */
  permitted?: boolean;
};

export type SubscriptionChange = { sid: string; identity: string; subscribe: boolean };

/**
 * The subscription changes that make "subscribed" equal "audio of someone in `wanted`" (plan V6 3b): audio of a
 * wanted person is subscribed, every other publication (people outside the set, and any non-audio track) is
 * unsubscribed. Returns only the publications whose state must change.
 */
export function reconcileSubscriptions(
  publications: readonly RemotePublication[],
  wanted: ReadonlySet<string>,
): SubscriptionChange[] {
  const changes: SubscriptionChange[] = [];
  for (const publication of publications) {
    const subscribe = publication.kind === "audio" && wanted.has(publication.identity);
    if (publication.subscribed !== subscribe) {
      changes.push({ sid: publication.sid, identity: publication.identity, subscribe });
    }
  }
  return changes;
}
