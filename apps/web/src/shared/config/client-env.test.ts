import { beforeEach, describe, expect, it, vi } from "vitest";

import { clientEnv, resolveClientEnv } from "./client-env";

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

describe("clientEnv.isProduction", () => {
  it("is true only in the production mode", () => {
    vi.stubEnv("MODE", "production");
    expect(clientEnv.isProduction).toBe(true);
    vi.stubEnv("MODE", "development");
    expect(clientEnv.isProduction).toBe(false);
  });
});

describe("clientEnv", () => {
  beforeEach(() => {
    vi.resetModules();
  });

  it("can be imported where there is no location (node tests)", async () => {
    expect(typeof location).toBe("undefined");

    await expect(import("./client-env")).resolves.toHaveProperty("clientEnv");
  });

  it("falls back to the page origin when VITE_WS_URL is empty", () => {
    vi.stubEnv("VITE_WS_URL", "");
    vi.stubGlobal("location", { origin: "http://localhost:5173" });

    expect(clientEnv.wsUrl).toBe("ws://localhost:5173/ws");
  });

  it("uses VITE_WS_URL from import.meta.env without touching location", () => {
    vi.stubEnv("VITE_WS_URL", "ws://localhost:8080/ws");

    expect(clientEnv.wsUrl).toBe("ws://localhost:8080/ws");
  });

  it("reads location lazily, on access", () => {
    vi.stubEnv("VITE_WS_URL", "");
    vi.stubGlobal("location", { origin: "http://a.test" });
    expect(clientEnv.wsUrl).toBe("ws://a.test/ws");

    vi.stubGlobal("location", { origin: "https://b.test" });
    expect(clientEnv.wsUrl).toBe("wss://b.test/ws");
  });

  it("exposes the Vite dev flag as isDev", () => {
    vi.stubEnv("DEV", true);
    expect(clientEnv.isDev).toBe(true);

    vi.stubEnv("DEV", false);
    expect(clientEnv.isDev).toBe(false);
  });

  it("exposes the Vitest mode as isTest", () => {
    vi.stubEnv("MODE", "test");
    expect(clientEnv.isTest).toBe(true);

    vi.stubEnv("MODE", "development");
    expect(clientEnv.isTest).toBe(false);
  });
});
