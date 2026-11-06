import { color } from "@/shared/ui/tokens";
export type DoorPlateColor = keyof typeof color.doorPlate;
const defaults: Readonly<Record<number, DoorPlateColor>> = { 1: "VIOLET", 2: "MINT", 3: "AMBER", 4: "PINK" };
export function resolveDoorPlate(slot: number, value = ""): DoorPlateColor {
  return Object.hasOwn(color.doorPlate, value) ? value as DoorPlateColor : defaults[slot] ?? "VIOLET";
}
