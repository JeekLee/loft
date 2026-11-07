import { useQueryClient } from "@tanstack/react-query";
import { libraryQueryKey } from "@/entities/library";
import { myUploadsQueryKey } from "@/entities/upload";
import { features } from "@/shared/config/features";

/** Partial writes and lost responses can commit even when the mutation rejects. */
export function useUploadSettlement() {
  const client = useQueryClient();
  return () => {
    return Promise.all([
      client.invalidateQueries({ queryKey: myUploadsQueryKey }),
      ...(features.bagLibrary ? [client.invalidateQueries({ queryKey: libraryQueryKey })] : []),
    ]);
  };
}
