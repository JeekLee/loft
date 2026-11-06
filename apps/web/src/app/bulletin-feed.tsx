import { useEffect, useRef } from "react";
import { setBoardUnread, useNotices } from "@/entities/bulletin";
import { isOnboarded, useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";

/** R3: member start, arrival in the hall and window focus; no polling or socket feed. */
export function BulletinFeed() {
  const { data: viewer } = useViewer();
  const enabled = viewer != null && isOnboarded(viewer);
  const { data, refetch } = useNotices(enabled);
  const floor = useWorldState(s => s.studio === null ? s.floor?.number : undefined);
  const previous = useRef<number | undefined>(undefined);
  useEffect(() => { setBoardUnread(enabled && (data?.unread ?? false)); }, [data, enabled]);
  useEffect(() => {
    if (enabled && floor === 1 && previous.current !== 1) void refetch();
    previous.current = floor;
  }, [enabled, floor, refetch]);
  useEffect(() => {
    if (!enabled) return;
    const focus = () => { void refetch(); };
    window.addEventListener("focus", focus);
    return () => window.removeEventListener("focus", focus);
  }, [enabled, refetch]);
  return null;
}
