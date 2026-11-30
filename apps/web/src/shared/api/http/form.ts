import { authCoordinator, CSRF_COOKIE, CSRF_HEADER, readCookie } from "./client";
import { ApiError, toApiError } from "./errors";

export type SendFormOptions = {
  method?: "POST" | "PUT";
  /** Upload progress 0..1 (the request body; ends at 1 once the server has it all). */
  onProgress?: (fraction: number) => void;
  signal?: AbortSignal;
};

const abortError = () => new DOMException("The upload was aborted.", "AbortError");

/**
 * Multipart requests (mp3 and cover uploads, M5 P9). `fetch` cannot report upload progress, so this one place uses
 * `XMLHttpRequest`, with the same rules as `request`: same-origin cookies, the CSRF header, JSON back, and every
 * non-2xx response thrown as an `ApiError` (a network failure is status 0).
 */
export async function sendForm<T = void>(path: string, form: FormData, options: SendFormOptions = {}): Promise<T> {
  const { method = "POST", onProgress } = options;
  const parts = Array.from(form.entries());
  const snapshot = () => { const body = new FormData(); for (const [name, value] of parts) body.append(name, value); return body; };
  const send = (recoverySignal?: AbortSignal) => new Promise<Response>((resolve, reject) => {
    const signal = recoverySignal && options.signal ? AbortSignal.any([recoverySignal, options.signal]) : recoverySignal ?? options.signal;
    if (signal?.aborted) {
      reject(abortError());
      return;
    }
    const xhr = new XMLHttpRequest();
    xhr.open(method, new URL(path, location.origin).toString());
    xhr.withCredentials = true;
    xhr.setRequestHeader("Accept", "application/json");
    const token = readCookie(CSRF_COOKIE);
    if (token !== null) xhr.setRequestHeader(CSRF_HEADER, token);
    if (onProgress) {
      xhr.upload.addEventListener("progress", (event) => {
        if (event.lengthComputable && event.total > 0) onProgress(Math.min(1, event.loaded / event.total));
      });
    }
    // Settles once: an abort rejects at once, whatever the request does afterwards.
    let settled = false;
    const done = () => {
      if (settled) return false;
      settled = true;
      signal?.removeEventListener("abort", onAbort);
      return true;
    };
    const onAbort = () => {
      if (!done()) return;
      xhr.abort();
      reject(abortError());
    };
    signal?.addEventListener("abort", onAbort, { once: true });

    xhr.addEventListener("load", () => {
      if (!done()) return;
      const headers = new Headers();
      const retryAfter = xhr.getResponseHeader("Retry-After");
      if (retryAfter !== null) headers.set("Retry-After", retryAfter);
      const marker = xhr.getResponseHeader("X-Loft-Auth-Failure");
      if (marker !== null) headers.set("X-Loft-Auth-Failure", marker);
      if (xhr.status >= 200 && xhr.status < 300) onProgress?.(1);
      resolve(new Response(xhr.status === 204 ? null : xhr.responseText || null, { status: xhr.status, headers }));
    });
    xhr.addEventListener("error", () => {
      if (done()) reject(new ApiError(0, null, "Network error"));
    });
    xhr.addEventListener("abort", () => {
      if (done()) reject(abortError());
    });
    xhr.send(snapshot());
  });
  const failed = await send();
  const response = await authCoordinator().recover({ path, body: snapshot(), replayable: true, send }, failed);
  if (!response.ok) throw await toApiError(response);
  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text === "" ? undefined : JSON.parse(text)) as T;
}
