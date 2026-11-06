import { StudioSlotState } from "@loft/protocol";
import { useId, useState } from "react";

import { type ElevatorFloor, useWorld, useWorldState, type WorldSlot } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";

/**
 * The elevator dialog. The map (W7) opens it at the elevator with `world.openElevator()`; it lists the
 * floors from the server's FloorList (floor number, online count, the floor's 4 studio slots — all
 * "비어있음" in M2) and rides with UseElevator. The server's FloorChanged closes it. With studios on (rule 11, M4)
 * each door also shows a lock mark and its head count; the store asks for the list again on FloorsChanged.
 */
export function ElevatorDialog() {
  const world = useWorld();
  const open = useWorldState((s) => s.elevator.open);
  if (!open) return null;
  return <ElevatorDialogContent onClose={world.closeElevator} />;
}

function ElevatorDialogContent({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const world = useWorld();
  const floors = useWorldState((s) => s.elevator.floors);
  const currentFloorId = useWorldState((s) => s.floor?.floorId ?? null);
  // Set by rideElevator, cleared only by FloorChanged (closes the dialog) or an error reply.
  const pending = useWorldState((s) => s.elevator.riding);
  const [studios] = useState(() => features.studios);

  return (
    <Modal title={t("world.elevator.title")} onClose={onClose}>
      {floors === null ? (
        <p className="text-sm text-text-muted">{t("world.elevator.loading")}</p>
      ) : (
        <ul aria-label={t("world.elevator.floors")} className="flex flex-col gap-2">
          {floors.map((floor) => (
            <li key={floor.floorId}>
              <FloorButton
                floor={floor}
                current={floor.floorId === currentFloorId}
                pending={pending !== null}
                studios={studios}
                onRide={() => world.rideElevator(floor.floorId)}
              />
            </li>
          ))}
        </ul>
      )}
      <p role="status" className="min-h-5 text-sm text-warm">
        {pending !== null ? t("world.elevator.moving") : ""}
      </p>
    </Modal>
  );
}

/**
 * While a ride is pending the buttons are `aria-disabled`, not `disabled`: a disabled button drops the
 * focus to <body>, outside the modal (review W6 I1). The current floor is plainly disabled.
 */
function FloorButton({
  floor,
  current,
  pending,
  studios,
  onRide,
}: {
  floor: ElevatorFloor;
  current: boolean;
  pending: boolean;
  studios: boolean;
  onRide: () => void;
}) {
  const { t } = useTranslation();
  const detailsId = useId();
  return (
    <button
      type="button"
      onClick={() => {
        if (!pending) onRide();
      }}
      disabled={current}
      aria-disabled={current || pending}
      aria-label={t("world.elevator.go", { number: floor.number })}
      aria-describedby={detailsId}
      className="flex min-h-10 w-full flex-col gap-2 rounded-lg border border-border bg-surface px-4 py-3 text-left transition-colors hover:border-primary aria-disabled:cursor-not-allowed aria-disabled:hover:border-border"
    >
      <span className="flex w-full items-baseline justify-between gap-3">
        <span className="font-sans font-semibold text-lg text-text">{t("world.floor", { number: floor.number })}</span>
        <span id={detailsId} className="flex items-baseline gap-2 text-sm text-text-muted">
          {current ? <span className="text-live">{t("world.elevator.current")}</span> : null}
          <span>{t("world.elevator.online", { count: floor.online })}</span>
        </span>
      </span>
      {floor.slots.length > 0 ? (
        <span className="grid w-full grid-cols-4 gap-1">
          {floor.slots.map((slot, index) =>
            studios ? (
              <SlotCell key={slot.slot || index} slot={slot} />
            ) : (
              <span key={index} className="truncate rounded border border-border px-2 py-1 text-center text-xs text-text-muted">
                {slot.state === StudioSlotState.EMPTY || slot.name === "" ? t("world.elevator.emptySlot") : slot.name}
              </span>
            ),
          )}
        </span>
      ) : null}
    </button>
  );
}

/** One door of a floor (M4): its name or 비어있음, a lock mark, and how many people are inside. */
function SlotCell({ slot }: { slot: WorldSlot }) {
  const { t } = useTranslation();
  const empty = slot.state === StudioSlotState.EMPTY || slot.state === StudioSlotState.UNSPECIFIED || slot.name === "";
  return (
    <span className="flex min-w-0 flex-col items-center gap-0.5 rounded border border-border px-2 py-1 text-center text-xs text-text-muted">
      <span className={`w-full truncate ${empty ? "" : "text-text"}`}>{empty ? t("world.elevator.emptySlot") : slot.name}</span>
      {empty ? null : (
        <span className="flex items-baseline gap-1">
          {slot.state === StudioSlotState.LOCKED ? <span className="text-warm">{t("world.elevator.slotLocked")}</span> : null}
          <span>{t("world.elevator.slotOnline", { count: slot.online })}</span>
        </span>
      )}
    </span>
  );
}
