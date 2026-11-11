import { useEffect } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { playlistApi, playlistQueryKey } from "@/shared/api/playback";
import { usePlaybackState } from "../ui/playback-context";

/** Only a revision of this channel can invalidate its playlist snapshot. */
export function useStudioPlaylist(studioId: string) {
  const client = useQueryClient();
  const version = usePlaybackState(s => s.state?.channelId === `studio:${studioId}` ? s.state.version : null);
  useEffect(() => { if (version !== null) void client.invalidateQueries({ queryKey: playlistQueryKey(studioId) }); }, [client, studioId, version]);
  return useQuery({ queryKey: playlistQueryKey(studioId), queryFn: ({ signal }) => playlistApi.get(studioId, signal) });
}
