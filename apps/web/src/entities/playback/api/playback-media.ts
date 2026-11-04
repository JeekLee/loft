import { http } from "@/shared/api/http";

import type { LyricsKind, PlaybackMedia } from "../model/types";

/**
 * `GET /api/playback/items/{itemId}/media` (P5 contract): the upload item's short-lived read URL, for the channel's
 * audience and admins only (ruling R9). `expiresAt` is an ISO instant. Hand-written until P5's OpenAPI entry lands in
 * `schema.d.ts`.
 */
export type PlaybackMediaDto = {
  audioUrl: string;
  coverUrl: string | null;
  lyrics: string | null;
  lyricsKind: LyricsKind;
  expiresAt: string;
};

export const toPlaybackMedia = (dto: PlaybackMediaDto): PlaybackMedia => ({
  audioUrl: dto.audioUrl,
  coverUrl: dto.coverUrl,
  lyrics: dto.lyrics,
  lyricsKind: dto.lyricsKind,
  expiresAt: Date.parse(dto.expiresAt),
});

export const fetchPlaybackMedia = async (itemId: string): Promise<PlaybackMedia> =>
  toPlaybackMedia(await http.get<PlaybackMediaDto>(`/api/playback/items/${encodeURIComponent(itemId)}/media`));
