import { beforeEach, describe, expect, it, vi } from "vitest";

import { clientEnv, resolveClientEnv, resolveFeatures } from "./client-env";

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

describe("resolveFeatures (rule 11: unfinished features stay dark)", () => {
  it("is off unless the flag is exactly \"true\"", () => {
    expect(resolveFeatures({}).studios).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_STUDIOS: "false" }).studios).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_STUDIOS: "1" }).studios).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_STUDIOS: "true" }).studios).toBe(true);
  });

  it("clientEnv.features reads VITE_FEATURE_STUDIOS", () => {
    vi.stubEnv("VITE_FEATURE_STUDIOS", "false");
    expect(clientEnv.features.studios).toBe(false);
    vi.stubEnv("VITE_FEATURE_STUDIOS", "true");
    expect(clientEnv.features.studios).toBe(true);
  });

  it("voice (M3, ruling R17) is its own flag, off unless exactly \"true\"", () => {
    expect(resolveFeatures({}).voice).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_VOICE: "yes" }).voice).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_VOICE: "true" }).voice).toBe(true);
    expect(resolveFeatures({ VITE_FEATURE_STUDIOS: "true" }).voice).toBe(false);
    vi.stubEnv("VITE_FEATURE_VOICE", "true");
    expect(clientEnv.features.voice).toBe(true);
    vi.stubEnv("VITE_FEATURE_VOICE", "");
    expect(clientEnv.features.voice).toBe(false);
  });

  it("playback (M5, ruling R16) is its own flag, off unless exactly \"true\"", () => {
    expect(resolveFeatures({}).playback).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_PLAYBACK: "1" }).playback).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_PLAYBACK: "true" }).playback).toBe(true);
    expect(resolveFeatures({ VITE_FEATURE_VOICE: "true" }).playback).toBe(false);
    vi.stubEnv("VITE_FEATURE_PLAYBACK", "true");
    expect(clientEnv.features.playback).toBe(true);
    vi.stubEnv("VITE_FEATURE_PLAYBACK", "");
    expect(clientEnv.features.playback).toBe(false);
  });
});

describe("clientEnv.isProduction", () => {
  it("is true only in the production mode", () => {
    vi.stubEnv("MODE", "production");
    expect(clientEnv.isProduction).toBe(true);
    vi.stubEnv("MODE", "development");
    expect(clientEnv.isProduction).toBe(false);
  });

  it("perform (M5 ruling R12) is its own flag, off unless exactly \"true\"", () => {
    expect(resolveFeatures({}).perform).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_PERFORM: "1" }).perform).toBe(false);
    expect(resolveFeatures({ VITE_FEATURE_PERFORM: "true" }).perform).toBe(true);
    expect(resolveFeatures({ VITE_FEATURE_PLAYBACK: "true" }).perform).toBe(false);
  });
});

it("studio management stays off unless its own flag is exactly true", () => {
  expect(resolveFeatures({}).studioManagement).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_MGMT: "1" }).studioManagement).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_MGMT: "true" }).studioManagement).toBe(true);
});

it("bag library stays off unless explicitly enabled, including the production default", () => {
  expect(resolveFeatures({}).bagLibrary).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_BAG_LIBRARY: "false" }).bagLibrary).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_BAG_LIBRARY: "true" }).bagLibrary).toBe(true);
});

it("friends defaults off and needs its explicit flag", () => {
  expect(resolveFeatures({}).friends).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_FRIENDS: "1" }).friends).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_FRIENDS: "true" }).friends).toBe(true);
});

it("studio playlist remains off unless explicitly enabled", () => {
  expect(resolveFeatures({}).studioPlaylist).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_PLAYLIST: "false" }).studioPlaylist).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_PLAYLIST: "true" }).studioPlaylist).toBe(true);
});

it("studio designs default off and require their own explicit flag", () => {
  expect(resolveFeatures({}).studioDesigns).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_DESIGNS: "1" }).studioDesigns).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_DESIGNS: "true" }).studioDesigns).toBe(true);
});

it("studio notices default off and require their own explicit flag", () => {
  expect(resolveFeatures({}).studioNotices).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_NOTICES: "1" }).studioNotices).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_NOTICES: "false" }).studioNotices).toBe(false);
  expect(resolveFeatures({ VITE_FEATURE_STUDIO_NOTICES: "true" }).studioNotices).toBe(true);
});
