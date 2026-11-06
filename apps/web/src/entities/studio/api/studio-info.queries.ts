import { useQuery } from "@tanstack/react-query";
import { studioApi } from "@/shared/api/studio";

export const studioInfoQueryKey = (id: string) => ["studio", id, "info"] as const;
/** REST identity metadata; live room name, lock and presences stay in the world store. */
export function useStudioInfo(id: string) {
  return useQuery({ queryKey: studioInfoQueryKey(id), queryFn: ({ signal }) => studioApi.info(id, { signal }), retry: false });
}
