/** The studio as far as queue rights go: `ownerUserId` is empty for a public studio (`WorldStudio`). */
export type QueueStudio = { ownerUserId: string };
/** Who looks at the queue: my user id (`null` until known) and whether my role is ADMIN. */
export type QueueViewer = { userId: string | null; isAdmin: boolean };

/**
 * Whether I may delete, reorder or skip this item (ruling R15, plan "권한", the server's P4 table): in a public studio
 * only the person who added it and admins, in an allocated studio anyone inside. The panel is shown inside the studio
 * only, so "inside" holds; the server checks again and answers PLY-005 / PLY-006 otherwise.
 */
export function canModifyItem(
  studio: QueueStudio,
  viewer: QueueViewer,
  item: { addedBy: { userId: string } },
): boolean {
  if (studio.ownerUserId !== "") return true;
  if (viewer.isAdmin) return true;
  return viewer.userId !== null && item.addedBy.userId === viewer.userId;
}
