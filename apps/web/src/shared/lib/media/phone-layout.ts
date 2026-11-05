import { useEffect, useState } from "react";
import { layout, phoneLayoutQuery } from "@/shared/ui/tokens";
import { useMediaQuery } from "./use-media-query";

export type PhoneLayout = "desktop" | "portrait" | "landscape";
export { phoneLayoutQuery };
const landscapeQuery = "(orientation: landscape)";
export function phoneLayout(width: number, height: number): PhoneLayout {
  return width <= layout.breakpoint.phoneWidth || height <= layout.breakpoint.phoneHeight ? (width > height ? "landscape" : "portrait") : "desktop";
}
export function usePhoneLayout(): PhoneLayout {
  const read = (): PhoneLayout => {
    if (typeof window.matchMedia !== "function") return "desktop";
    return window.matchMedia(phoneLayoutQuery).matches ? (window.matchMedia(landscapeQuery).matches ? "landscape" : "portrait") : "desktop";
  };
  const [mode, setMode] = useState<PhoneLayout>(read);
  useEffect(() => {
    if (typeof window.matchMedia !== "function") return;
    const queries = [window.matchMedia(phoneLayoutQuery), window.matchMedia(landscapeQuery)];
    let previous = { width: window.innerWidth, height: window.innerHeight };
    const update = () => {
      const width = window.innerWidth, height = window.innerHeight;
      const editing = document.activeElement?.matches("input, textarea, [contenteditable='true'], [contenteditable='']");
      // resizes-content can invert the viewport aspect ratio without a device rotation.
      // Retain the pre-keyboard frame while only height shrinks; a rotation changes width.
      if (editing && width === previous.width && height < previous.height) return;
      previous = { width, height };
      setMode(queries[0]!.matches ? (queries[1]!.matches ? "landscape" : "portrait") : "desktop");
    };
    queries.forEach(query => query.addEventListener("change", update));
    window.addEventListener("resize", update);
    return () => {
      queries.forEach(query => query.removeEventListener("change", update));
      window.removeEventListener("resize", update);
    };
  }, []);
  return mode;
}
/** R24: a touch laptop with a mouse must retain PC performing. */
export function isTouchPrimary(): boolean {
  return typeof window !== "undefined" && typeof window.matchMedia === "function" &&
    window.matchMedia("(pointer: coarse)").matches && !window.matchMedia("(any-pointer: fine)").matches;
}
export function useTouchPrimary() {
  const coarse = useMediaQuery("(pointer: coarse)");
  const fine = useMediaQuery("(any-pointer: fine)");
  return coarse && !fine;
}
