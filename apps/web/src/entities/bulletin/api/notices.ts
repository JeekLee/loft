import { queryOptions, useQuery } from "@tanstack/react-query";
import { type components, http } from "@/shared/api/http";
export type BulletinNotice = components["schemas"]["Notice"];
export type NoticeList = components["schemas"]["NoticeList"];
export const noticesQueryKey = ["bulletin", "notices"] as const;
export const bulletinApi = {
  list: (signal?: AbortSignal) => http.get<NoticeList>("/api/notices", { signal }),
  seen: () => http.post<void>("/api/notices/seen"),
};
export const noticesQueryOptions = () => queryOptions({
  queryKey: noticesQueryKey,
  queryFn: ({ signal }) => bulletinApi.list(signal),
  refetchOnWindowFocus: false,
});
export function useNotices(enabled = true) { return useQuery({ ...noticesQueryOptions(), enabled }); }
export function orderNotices(notices: readonly BulletinNotice[]) {
  return [...notices].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.createdAt.localeCompare(a.createdAt));
}
