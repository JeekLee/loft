import { StudioKind } from "@loft/protocol";

/** The studio as far as queue rights go (`WorldStudio`): its kind, and the owner id as the fallback for UNSPECIFIED. */
export type QueueStudio = { kind: StudioKind; ownerUserId: string };
/** Who looks at the queue: my user id (`null` until known) and whether my role is ADMIN. */
export type QueueViewer = { userId: string | null; isAdmin: boolean };

const isPublic = (studio: QueueStudio) =>
  studio.kind === StudioKind.PUBLIC ? true : studio.kind === StudioKind.ALLOCATED ? false : studio.ownerUserId === "";

/**
 * Whether I may delete, reorder or skip this item (ruling R15, plan "권한", the server's P4 table): in a public studio
 * only the person who added it and admins, in an allocated studio anyone inside. Decided by the studio's kind (review
 * M3); an UNSPECIFIED kind (an older server) falls back to "no owner = public". The panel is shown inside the studio
 * only, so "inside" holds; the server checks again and answers PLY-005 / PLY-006 otherwise.
 */
export function canModifyItem(studio: QueueStudio, viewer: QueueViewer, item: { addedBy: { userId: string } }): boolean {
  if (!isPublic(studio)) return true;
  if (viewer.isAdmin) return true;
  return viewer.userId !== null && item.addedBy.userId === viewer.userId;
}
