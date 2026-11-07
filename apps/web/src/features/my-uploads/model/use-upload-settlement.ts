import { useQueryClient } from "@tanstack/react-query";
import { libraryQueryKey } from "@/entities/library";
import { myUploadsQueryKey } from "@/entities/upload";
import { features } from "@/shared/config/features";

/** Partial writes and lost responses can commit even when the mutation rejects. */
export function useUploadSettlement() {
  const client = useQueryClient();
  return () => {
    void client.invalidateQueries({ queryKey: myUploadsQueryKey });
    if (features.bagLibrary) void client.invalidateQueries({ queryKey: libraryQueryKey });
  };
}
