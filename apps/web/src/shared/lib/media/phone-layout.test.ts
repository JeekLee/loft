// @vitest-environment jsdom
import { cleanup, renderHook } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { phoneLayout, usePhoneLayout, isTouchPrimary } from "./phone-layout";
afterEach(() => { cleanup(); vi.unstubAllGlobals(); });
it.each([[412,915,"portrait"],[915,412,"landscape"],[767,900,"portrait"],[768,768,"desktop"],[1366,768,"desktop"],[1920,1080,"desktop"],[1000,500,"landscape"],[500,500,"portrait"]] as const)("classifies %s by %s", (width,height,expected) => {
  expect(phoneLayout(width,height)).toBe(expected);
});
it("subscribes to phone breakpoint and orientation", () => {
  vi.stubGlobal("matchMedia", (query: string) => ({ matches: query.includes("max-width"), addEventListener: vi.fn(), removeEventListener: vi.fn() }));
  expect(renderHook(usePhoneLayout).result.current).toBe("portrait");
});
it("blocks only coarse primary devices without any fine pointer", () => {
  for (const [coarse,fine,expected] of [[true,false,true],[true,true,false],[false,false,false]]) {
    vi.stubGlobal("matchMedia", (query: string) => ({ matches: query === "(pointer: coarse)" ? coarse : fine }));
    expect(isTouchPrimary()).toBe(expected);
  }
});
