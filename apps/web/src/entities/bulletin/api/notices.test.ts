import { expect, it } from "vitest";
import { type BulletinNotice, orderNotices } from "./notices";

it("preserves server pinned, microsecond timestamp and id tie-break order", () => {
  const notice = (id: string, createdAt: string, pinned = false): BulletinNotice => ({
    id, title: id, body: id, pinned, createdAt, updatedAt: createdAt,
  });
  const notices = [
    notice("pinned", "2026-11-01T10:00:00Z", true),
    notice("newer", "2026-11-06T10:00:00.123001Z"),
    notice("z", "2026-11-06T10:00:00.123Z"),
    notice("a", "2026-11-06T10:00:00.123Z"),
    notice("fraction", "2026-11-06T10:00:00.001Z"),
    notice("whole", "2026-11-06T10:00:00Z"),
  ];
  expect(orderNotices(notices)).toEqual(notices);
});
