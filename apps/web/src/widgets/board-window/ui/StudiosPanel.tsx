import { features } from "@/shared/config/features";
import { StudioSlotState } from "@loft/protocol";
import { useEffect } from "react";
import { useWorld, useWorldState, type WorldSlot } from "@/entities/world";
import { resolveDoorPlate } from "@/shared/lib/studio";
import { color } from "@/shared/ui/tokens";
import { BoardLock } from "./icons";
import { useTranslation } from "@/shared/lib/i18n";

export function StudiosPanel() {
  const world = useWorld();
  const { t } = useTranslation();
  const directory = useWorldState(s => s.directory);
  const status = useWorldState(s => s.status);
  useEffect(() => {
    world.openStudioDirectory();
    return () => world.closeStudioDirectory();
  }, [world, status]);
  return <section className="flex min-w-0 flex-col gap-6">
    <h3 className="font-sans font-semibold text-xl">{t("board.studios")}</h3>
    <p className="border-l-2 border-primary bg-surface-raised p-4 text-base text-text">{t("board.elevatorHint")}</p>
    {directory.floors === null ? <p role="status">{t(status === "offline" ? "board.offline" : "board.loading")}</p> : <>
      {[...directory.floors].sort((a, b) => a.number - b.number).map(floor => <section key={floor.floorId} className="min-w-0">
        <h4 className="mb-3 font-semibold">{t("world.floor", { number: floor.number })}</h4>
        <ul className="flex flex-col">
          {(floor.number === 1 ? directory.publicStudios : floor.slots).map(slot => <SlotRow key={slot.slot} slot={slot} publicStudio={floor.number === 1} />)}
        </ul>
      </section>)}
    </>}
  </section>;
}
function SlotRow({ slot, publicStudio }: { slot: WorldSlot; publicStudio: boolean }) {
  const { t } = useTranslation();
  const empty = slot.state === StudioSlotState.EMPTY || slot.state === StudioSlotState.UNSPECIFIED || !slot.name;
  return <li className={`flex flex-wrap justify-between gap-3 border-b border-border text-base ${features.studioManagement ? "items-start py-4" : "items-center py-3"}`}>
    {features.studioManagement ? <div className="min-w-0 flex-1">
      <p className={empty ? "text-text-muted" : "break-words text-text"}>
        {features.studioManagement && !publicStudio ? <span aria-hidden="true" data-plate-color={empty ? "empty" : resolveDoorPlate(slot.slot, slot.plateColor)} className="board-plate-chip" style={{ borderColor: color.bg, backgroundColor: empty ? color.text.muted : color.doorPlate[resolveDoorPlate(slot.slot, slot.plateColor)] }} /> : null}
        {t("board.slot", { slot: slot.slot, name: empty ? t("world.elevator.emptySlot") : slot.name })}</p>
      {features.studioManagement && !publicStudio && !empty && slot.intro ? <p className="mt-1 break-words text-sm text-text-muted">{slot.intro}</p> : null}
    </div> : <span className={empty ? "text-text-muted" : "break-words text-text"}>{t("board.slot", { slot: slot.slot, name: empty ? t("world.elevator.emptySlot") : slot.name })}</span>}
    <span className="flex flex-wrap gap-2 text-sm text-text-muted">{empty ? t("board.unallocated") : <>
      <span>{t("world.elevator.slotOnline", { count: slot.online })}</span>
      {publicStudio ? <span>{t("board.public")}</span> : null}
      {slot.state === StudioSlotState.LOCKED ? <span className="flex items-center gap-1"><BoardLock />{t("board.locked")}</span> : null}
    </>}</span>
  </li>;
}
