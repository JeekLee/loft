import { MutationCache, QueryCache, QueryClient } from "@tanstack/react-query";

import { clearViewerSession, setViewer, viewerQueryKey } from "@/entities/viewer";
import { isApiError } from "@/shared/api/http";

const MAX_RETRIES = 2;

/**
 * App-wide TanStack Query client. Any 401 from a query or mutation means the session is gone:
 * the viewer cache becomes `null`, which the route guard turns into `/login` and the realtime
 * connection into a disconnect. A 403 `COM-403` (CSRF rejected) usually means the same: another
 * tab logged out or deleted the account and the CSRF cookie went with the session, so the viewer
 * is re-checked (the refetch gets the 401 → `null`). 4xx errors are answers, not glitches, so they are not retried.
 */
export function createQueryClient(): QueryClient {
  const onError = (error: unknown) => {
    if (isApiError(error, 401)) setViewer(queryClient, null);
    else if (isApiError(error, 403) && error.code === "COM-403") void queryClient.invalidateQueries({ queryKey: viewerQueryKey });
  };
  const queryClient: QueryClient = new QueryClient({
    queryCache: new QueryCache({ onError }),
    mutationCache: new MutationCache({ onError }),
    defaultOptions: {
      queries: {
        retry: (failureCount, error) => !(isApiError(error) && error.status < 500) && failureCount < MAX_RETRIES,
      },
    },
  });
  window.addEventListener("loft-auth-logout", () => { clearViewerSession(queryClient); });
  window.addEventListener("focus", () => { void queryClient.invalidateQueries({ queryKey: viewerQueryKey }); });
  return queryClient;
}
