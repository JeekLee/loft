import { toApiError } from "./errors";

/** Spring Security's cookie CSRF token (non-HttpOnly) and the header it expects back. */
export const CSRF_COOKIE = "XSRF-TOKEN";
export const CSRF_HEADER = "X-XSRF-TOKEN";

const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

export type RequestOptions = {
  method?: string;
  /** Sent as JSON. */
  body?: unknown;
  signal?: AbortSignal;
  /** Processed binary body (door photos); JSON body remains the default. */
  binary?: Blob;
};

/** A cookie's URI-decoded value; a value that isn't valid URI encoding is returned as is. */
export function readCookie(name: string, cookies: string = document.cookie): string | null {
  for (const pair of cookies.split(";")) {
    const index = pair.indexOf("=");
    if (index < 0) continue;
    if (pair.slice(0, index).trim() === name) return decodeCookieValue(pair.slice(index + 1).trim());
  }
  return null;
}

function decodeCookieValue(value: string): string {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

/**
 * The one place that talks to the REST API: same-origin cookies, CSRF header on unsafe methods,
 * JSON in and out, and every non-2xx response thrown as an `ApiError`.
 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = (options.method ?? "GET").toUpperCase();
  const headers = new Headers({ Accept: "application/json" });
  let body: string | Blob | undefined;
  if (options.binary) {
    headers.set("Content-Type", options.binary.type);
    body = options.binary;
  }
  if (options.body !== undefined) {
    headers.set("Content-Type", "application/json");
    body = JSON.stringify(options.body);
  }
  if (!SAFE_METHODS.has(method)) {
    const token = readCookie(CSRF_COOKIE);
    if (token !== null) headers.set(CSRF_HEADER, token);
  }

  const response = await fetch(new URL(path, location.origin), {
    method,
    headers,
    body,
    credentials: "include",
    signal: options.signal,
  });
  if (!response.ok) throw await toApiError(response);
  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text === "" ? undefined : JSON.parse(text)) as T;
}

type Options = Omit<RequestOptions, "method" | "body">;

export const http = {
  get: <T>(path: string, options?: Options) => request<T>(path, { ...options, method: "GET" }),
  put: <T>(path: string, body?: unknown, options?: Options) => request<T>(path, { ...options, method: "PUT", body }),
  patch: <T>(path: string, body?: unknown, options?: Options) => request<T>(path, { ...options, method: "PATCH", body }),
  post: <T = void>(path: string, body?: unknown, options?: Options) =>
    request<T>(path, { ...options, method: "POST", body }),
  delete: <T = void>(path: string, options?: Options) => request<T>(path, { ...options, method: "DELETE" }),
};
