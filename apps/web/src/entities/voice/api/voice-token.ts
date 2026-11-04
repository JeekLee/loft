import { http } from "@/shared/api/http";

import type { VoiceToken } from "../model/ports";

/**
 * `POST /api/voice/token` (M3 V4, CSRF + session cookie) → `{ token, url }`; the LiveKit room is inside the token.
 * 401 anonymous, 403 onboarding incomplete, 429 `COM-429` + Retry-After (`ApiError.retryAfterMs`), 404 when the
 * server's `loft.features.voice` is off. The type is hand-written until V4's OpenAPI entry lands in `schema.d.ts`.
 */
export const fetchVoiceToken = (): Promise<VoiceToken> => http.post<VoiceToken>("/api/voice/token");
