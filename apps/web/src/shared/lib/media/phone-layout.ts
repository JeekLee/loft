import { layout, phoneLayoutQuery } from "@/shared/ui/tokens";
import { useMediaQuery } from "./use-media-query";

export type PhoneLayout = "desktop" | "portrait" | "landscape";
export { phoneLayoutQuery };
const landscapeQuery = "(orientation: landscape)";
export function phoneLayout(width: number, height: number): PhoneLayout {
  return width <= layout.breakpoint.phoneWidth || height <= layout.breakpoint.phoneHeight ? (width > height ? "landscape" : "portrait") : "desktop";
}
export function usePhoneLayout(): PhoneLayout {
  const phone = useMediaQuery(phoneLayoutQuery);
  const landscape = useMediaQuery(landscapeQuery);
  return phone ? (landscape ? "landscape" : "portrait") : "desktop";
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
