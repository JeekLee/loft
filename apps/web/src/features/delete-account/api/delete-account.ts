import { http } from "@/shared/api/http";

/** `DELETE /api/me`: deletes the account; the server ends all of the user's sessions. */
export function deleteAccount(): Promise<void> {
  return http.delete("/api/me");
}
