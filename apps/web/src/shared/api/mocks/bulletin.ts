import { http, HttpResponse } from "msw";
import type { components } from "@/shared/api/http";
type Notice = components["schemas"]["Notice"];
export const mockNotices: Notice[] = [
  { id: "notice-welcome", title: "처음 오셨나요? Loft 이용 안내", body: "Loft에 오신 걸 환영해요.\n\n홀에서는 자유롭게 이야기하고 음악을 들어요.\n작업실이 필요하면 신청 탭에서 신청해 주세요.\n\n배정된 작업실은 엘리베이터로 찾아가요.", pinned: true, createdAt: "2026-11-06T00:00:00Z", updatedAt: "2026-11-06T00:00:00Z" },
  { id: "notice-studios", title: "11월 작업실 신청을 받고 있어요", body: "하고 싶은 작업을 알려 주세요.\n승인되면 작업실을 자동으로 배정해요.", pinned: false, createdAt: "2026-11-05T00:00:00Z", updatedAt: "2026-11-05T00:00:00Z" },
];
/** Stateful member contract; seen remains cleared across refetches. */
export function createBulletinMock({ notices = mockNotices, unread = notices.length > 0 }: { notices?: Notice[]; unread?: boolean } = {}) {
  const calls: string[] = [];
  return { calls, handlers: [
    http.get("/api/notices", () => { calls.push("list"); return HttpResponse.json({ notices: [...notices].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.createdAt.localeCompare(a.createdAt)).slice(0, 50), unread }); }),
    http.post("/api/notices/seen", () => { calls.push("seen"); unread = false; return new HttpResponse(null, { status: 204 }); }),
  ] };
}
