import { http, isApiError } from "@/shared/api/http";

import type { VoiceToken } from "../model/ports";

const post = () => http.post<VoiceToken>("/api/voice/token");

/**
 * `POST /api/voice/token` (M3 V4, CSRF + session cookie) → `{ token, url }`; the LiveKit room is inside the token.
 * 401 anonymous, 403 onboarding incomplete, 429 `COM-429` + Retry-After (`ApiError.retryAfterMs`), 404 when the
 * server's `loft.features.voice` is off. The type is hand-written until V4's OpenAPI entry lands in `schema.d.ts`.
 *
 * A 403 `COM-403` is a CSRF failure (the `XSRF-TOKEN` cookie is missing or was rotated), not a refusal: the session
 * would otherwise treat it like a 401 and stop voice until the next world join (M3 final review M7). So it is retried
 * once after `GET /api/me`, which re-plants the cookie (the server loads its CSRF token on every request). A second
 * failure, or a failing refresh (e.g. 401), is thrown as is and the session handles it as before.
 */
export const fetchVoiceToken = async (): Promise<VoiceToken> => {
  try {
    return await post();
  } catch (error) {
    if (!isApiError(error, 403) || error.code !== "COM-403") throw error;
    await http.get("/api/me");
    return post();
  }
};
