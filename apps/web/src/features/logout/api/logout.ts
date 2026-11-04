import { http } from "@/shared/api/http";

/** `POST /api/logout`: ends the server session (and closes this user's sockets of that session). */
export function logout(): Promise<void> {
  return http.post("/api/logout");
}
