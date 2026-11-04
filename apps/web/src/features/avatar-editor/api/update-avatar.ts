import type { Viewer } from "@/entities/viewer";
import { type components, http } from "@/shared/api/http";

export type AvatarRequest = components["schemas"]["AvatarRequest"];

/** `PUT /api/me/avatar`: the onboarding avatar step or a later change; CSRF header via the http client. */
export function updateAvatar(look: AvatarRequest): Promise<Viewer> {
  return http.put<Viewer>("/api/me/avatar", look);
}
