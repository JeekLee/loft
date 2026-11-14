import { describe, expect, it } from "vitest";

import { redactSecrets } from "../e2e/live/support/redact";

// A LiveKit-style access token (header.payload.signature, base64url); not a real credential.
const JWT = "eyJhbGciOiJIUzI1NiJ9.eyJpc3MiOiJlMmUiLCJzdWIiOiJ1c2VyIiwidmlkZW8iOnsicm9vbUpvaW4iOnRydWV9fQ.c2lnbmF0dXJlLXNpZ25hdHVyZQ";

describe("live diagnostics redaction (M21 L2)", () => {
  it("removes JWTs from raw log lines and from JSON text", () => {
    const line = `2026-11-14T00:00:00Z DEBUG livekit auth failed {"token": "${JWT}"}`;
    expect(redactSecrets(line, [])).not.toContain(JWT);
    expect(redactSecrets(line, [])).toContain('"token": "<jwt>"');
    const json = JSON.stringify({ last: [line] });
    expect(redactSecrets(json, [])).not.toMatch(/eyJ[\w-]+\.[\w-]+\.[\w-]+/u);
  });

  it("removes token query parameters and Authorization credentials", () => {
    const text = [
      "GET /rtc?access_token=abc.def&auto_subscribe=1",
      "ws://127.0.0.1:7880/rtc/validate?token=opaque123&sdk=js",
      "Authorization: Bearer opaque-bearer-value",
      JSON.stringify({ headers: { Authorization: "Bearer json-bearer-value" } }),
    ].join("\n");
    const out = redactSecrets(text, []);
    for (const leaked of ["abc.def", "opaque123", "opaque-bearer-value", "json-bearer-value"]) expect(out).not.toContain(leaked);
    expect(out).toContain("access_token=<redacted>&auto_subscribe=1");
    expect(out).toContain("token=<redacted>&sdk=js");
  });

  it("removes the run's key and secret wherever they appear, and apiKey fields", () => {
    const out = redactSecrets('{"apiKey": "e2e0011223344556677", "x": "secret-0123456789abcdef in text"}', ["secret-0123456789abcdef"]);
    expect(out).toBe('{"apiKey": "<redacted>", "x": "<redacted> in text"}');
    // Inside a JSON string (the log line is itself a JSON string value in the diagnostics file).
    expect(redactSecrets(JSON.stringify('{"api_key": "e2e9988"}'), [])).toBe(JSON.stringify('{"api_key": "<redacted>"}'));
  });

  it("leaves ordinary diagnostics alone", () => {
    const text = '{"candidate": "candidate:0 1 UDP 2122252543 192.168.21.62 40743 typ host", "iceServers": ["stun:127.0.0.1:51894"]}';
    expect(redactSecrets(text, [])).toBe(text);
  });
});
