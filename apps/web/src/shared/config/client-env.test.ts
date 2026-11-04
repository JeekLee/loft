import { beforeEach, describe, expect, it, vi } from "vitest";

// `client-env` reads `location` at load time; the node test env has none.
vi.hoisted(() => {
  vi.stubGlobal("location", { origin: "http://localhost:5173" });
});

const { resolveClientEnv } = await import("./client-env");

describe("resolveClientEnv", () => {
  it("uses VITE_WS_URL when it is set", () => {
    const env = resolveClientEnv({ VITE_WS_URL: "wss://loft.example/ws" }, "http://localhost:5173");

    expect(env.wsUrl).toBe("wss://loft.example/ws");
  });

  it("derives the ws url from the page origin when VITE_WS_URL is missing", () => {
    const env = resolveClientEnv({}, "http://localhost:5173");

    expect(env.wsUrl).toBe("ws://localhost:5173/ws");
  });

  it("treats an empty VITE_WS_URL as missing", () => {
    const env = resolveClientEnv({ VITE_WS_URL: "" }, "https://loft.example");

    expect(env.wsUrl).toBe("wss://loft.example/ws");
  });
});

describe("clientEnv", () => {
  beforeEach(() => {
    vi.resetModules();
    vi.stubGlobal("location", { origin: "http://localhost:5173" });
  });

  it("falls back to the page origin when VITE_WS_URL is not set", async () => {
    vi.stubEnv("VITE_WS_URL", "");

    const { clientEnv } = await import("./client-env");

    expect(clientEnv).toEqual({ wsUrl: "ws://localhost:5173/ws" });
  });

  it("uses VITE_WS_URL from import.meta.env", async () => {
    vi.stubEnv("VITE_WS_URL", "ws://localhost:8080/ws");

    const { clientEnv } = await import("./client-env");

    expect(clientEnv).toEqual({ wsUrl: "ws://localhost:8080/ws" });
  });
});
