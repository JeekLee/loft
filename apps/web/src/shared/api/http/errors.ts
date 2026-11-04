import type { components } from "./schema";

/** Error body of every non-2xx server response (`dev.jeeklee.loft.api.error.ErrorResponse`, generated). */
export type ErrorResponse = components["schemas"]["ErrorResponse"];

/** A non-2xx HTTP response. `code` is the `ErrorResponse` code (`COM-401`, `IDN-001`, …), `null` if the body had none. */
export class ApiError extends Error {
  override readonly name = "ApiError";
  readonly status: number;
  readonly code: string | null;

  constructor(status: number, code: string | null, message?: string) {
    super(message ?? (code === null ? `HTTP ${status}` : `HTTP ${status} ${code}`));
    this.status = status;
    this.code = code;
  }
}

export function isApiError(error: unknown, status?: number): error is ApiError {
  return error instanceof ApiError && (status === undefined || error.status === status);
}

function isErrorResponse(body: unknown): body is ErrorResponse {
  return typeof body === "object" && body !== null && typeof (body as { code?: unknown }).code === "string";
}

/** Reads an error response into an `ApiError`; a body that isn't an `ErrorResponse` yields `code: null`. */
export async function toApiError(response: Response): Promise<ApiError> {
  let body: unknown = null;
  try {
    body = await response.json();
  } catch {
    // Not JSON (proxy error page, empty body).
  }
  return isErrorResponse(body)
    ? new ApiError(response.status, body.code, body.message)
    : new ApiError(response.status, null);
}
