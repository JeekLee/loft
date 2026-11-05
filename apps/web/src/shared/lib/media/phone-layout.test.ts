// @vitest-environment jsdom
import { act, cleanup, renderHook } from "@testing-library/react";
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

it("keeps portrait through a focused keyboard height resize but follows a width rotation", () => {
  let width = 375, height = 667;
  const listeners = new Set<() => void>();
  vi.stubGlobal("innerWidth", width);
  vi.stubGlobal("innerHeight", height);
  vi.stubGlobal("matchMedia", (query: string) => ({
    get matches() { return query.includes("orientation") ? width > height : width <= 767 || height <= 500; },
    addEventListener: (_: string, listener: () => void) => listeners.add(listener),
    removeEventListener: (_: string, listener: () => void) => listeners.delete(listener),
  }));
  const { result } = renderHook(usePhoneLayout);
  expect(result.current).toBe("portrait");
  const input = document.createElement("input");
  document.body.append(input); input.focus();
  const resize = (w: number, h: number) => act(() => {
    width = w; height = h;
    vi.stubGlobal("innerWidth", width); vi.stubGlobal("innerHeight", height);
    listeners.forEach(listener => listener());
    window.dispatchEvent(new Event("resize"));
  });
  resize(375, 359);
  expect(result.current).toBe("portrait");
  resize(412, 915);
  resize(915, 412);
  expect(result.current).toBe("landscape");
  input.remove();
});
