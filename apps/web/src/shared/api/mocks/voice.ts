import { http, type HttpHandler, HttpResponse } from "msw";

import { errorBody } from "./identity";

/**
 * Fake of `POST /api/voice/token` (M3 V4 contract) for tests and the dev mocks: 200 `{ token, url }`, or a
 * scripted failure (401 `COM-401`, 403 `IDN-004`, 404 when the server's voice flag is off, 429 `COM-429` +
 * Retry-After, 5xx). The server checks CSRF like every POST; `csrfToken` makes the mock check it too.
 */
export type VoiceTokenMockOptions = {
  token?: string;
  url?: string;
  /** Answers in order, then 200. */
  failures?: { status: number; code: string; retryAfterSeconds?: number }[];
  csrfToken?: string;
  /** Always 404 (voice off on this server): the dev mocks have no LiveKit to connect to. */
  unavailable?: boolean;
};

export type VoiceTokenMock = {
  handlers: HttpHandler[];
  /** Number of token requests answered. */
  readonly calls: number;
};

export function createVoiceTokenMock(options: VoiceTokenMockOptions = {}): VoiceTokenMock {
  const failures = [...(options.failures ?? [])];
  let calls = 0;
  const handler = http.post("/api/voice/token", ({ request }) => {
    calls += 1;
    if (options.csrfToken !== undefined && request.headers.get("X-XSRF-TOKEN") !== options.csrfToken) {
      return HttpResponse.json(errorBody("COM-403"), { status: 403 });
    }
    if (options.unavailable) return HttpResponse.json(errorBody("COM-404"), { status: 404 });
    const failure = failures.shift();
    if (failure) {
      const headers: Record<string, string> =
        failure.retryAfterSeconds === undefined ? {} : { "Retry-After": String(failure.retryAfterSeconds) };
      return HttpResponse.json(errorBody(failure.code), { status: failure.status, headers });
    }
    return HttpResponse.json({ token: options.token ?? "mock-livekit-token", url: options.url ?? "ws://localhost:7880" });
  });
  return {
    handlers: [handler],
    get calls() {
      return calls;
    },
  };
}
