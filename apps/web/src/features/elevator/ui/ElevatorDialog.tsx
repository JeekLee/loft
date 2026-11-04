import { StudioSlotState } from "@loft/protocol";
import { useEffect, useId, useState } from "react";

import { type ElevatorFloor, useWorld, useWorldState } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";

/**
 * The elevator dialog. The map (W7) opens it at the elevator with `world.openElevator()`; it lists the
 * floors from the server's FloorList (floor number, online count, the floor's 4 studio slots — all
 * "빈 칸" in M2) and rides with UseElevator. The server's FloorChanged closes it.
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
  const noticeId = useWorldState((s) => s.notice?.id ?? null);
  const [pending, setPending] = useState<string | null>(null);

  // An error reply (e.g. not at the elevator) ends the ride attempt; the notice says why.
  useEffect(() => {
    setPending(null);
  }, [noticeId]);

  const ride = (floorId: string) => {
    setPending(floorId);
    world.rideElevator(floorId);
  };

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
                disabled={pending !== null}
                onRide={() => ride(floor.floorId)}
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

function FloorButton({
  floor,
  current,
  disabled,
  onRide,
}: {
  floor: ElevatorFloor;
  current: boolean;
  disabled: boolean;
  onRide: () => void;
}) {
  const { t } = useTranslation();
  const detailsId = useId();
  return (
    <button
      type="button"
      onClick={onRide}
      disabled={current || disabled}
      aria-label={t("world.elevator.go", { number: floor.number })}
      aria-describedby={detailsId}
      className="flex min-h-10 w-full flex-col gap-2 rounded-lg border border-border bg-surface px-4 py-3 text-left transition-colors hover:border-primary disabled:cursor-not-allowed disabled:hover:border-border"
    >
      <span className="flex w-full items-baseline justify-between gap-3">
        <span className="font-pixel text-lg text-text">{t("world.floor", { number: floor.number })}</span>
        <span id={detailsId} className="flex items-baseline gap-2 text-sm text-text-muted">
          {current ? <span className="text-live">{t("world.elevator.current")}</span> : null}
          <span>{t("world.elevator.online", { count: floor.online })}</span>
        </span>
      </span>
      {floor.slots.length > 0 ? (
        <span className="grid w-full grid-cols-4 gap-1">
          {floor.slots.map((slot, index) => (
            <span key={index} className="truncate rounded border border-border px-2 py-1 text-center text-xs text-text-muted">
              {slot.state === StudioSlotState.EMPTY || slot.name === "" ? t("world.elevator.emptySlot") : slot.name}
            </span>
          ))}
        </span>
      ) : null}
    </button>
  );
}
