import { queryOptions } from "@tanstack/react-query";

import { type components, http, isApiError } from "@/shared/api/http";

export type AdminNotice = components["schemas"]["AdminNotice"];
export type NoticeRequest = components["schemas"]["NoticeRequest"];
type Notice = components["schemas"]["Notice"];
export const adminNoticeKey = ["admin", "notices"] as const;
export const adminNoticeApi = {
  list: (signal?: AbortSignal) => http.get<AdminNotice[]>("/api/admin/notices", { signal }),
  create: (body: NoticeRequest) => http.post<Notice>("/api/admin/notices", body),
  edit: (id: string, body: NoticeRequest) => http.put<Notice>(`/api/admin/notices/${encodeURIComponent(id)}`, body),
  remove: (id: string) => http.delete(`/api/admin/notices/${encodeURIComponent(id)}`),
};
export const adminNoticesQuery = () =>
  queryOptions({
    queryKey: adminNoticeKey,
    queryFn: ({ signal }) => adminNoticeApi.list(signal),
  });
export function adminNoticeErrorKey(error: unknown) {
  if (isApiError(error)) {
    if (error.status === 403) return "studio.error.forbidden";
    if (error.status === 429) return "studio.error.failed";
    if (error.code === "BLT-001") return "admin.notices.error.title";
    if (error.code === "BLT-002") return "admin.notices.error.body";
    if (error.status === 404) return "admin.notices.error.missing";
    if (error.status === 409) return "admin.notices.error.stale";
  }
  return "studio.error.failed";
}
