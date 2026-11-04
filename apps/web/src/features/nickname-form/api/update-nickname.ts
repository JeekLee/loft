import type { Viewer } from "@/entities/viewer";
import { http } from "@/shared/api/http";

/** `PUT /api/me/nickname`: first nickname or rename; the server assigns (or keeps) the tag. */
export function updateNickname(name: string): Promise<Viewer> {
  return http.put<Viewer>("/api/me/nickname", { name });
}
